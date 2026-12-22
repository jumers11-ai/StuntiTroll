(function () {
  "use strict";

  // ---------------------------------------------------------------------------
  // AdminTask – plugin Revenge/Bunny/Vendetta
  // Przyciski w profilu użytkownika:
  //   1) losowe przerzucanie gracza po kanałach głosowych (on/off)
  //   2) losowy pseudonim (ciągi cyfr) co ułamek sekundy (on/off)
  // Wymaga uprawnień: Przenoszenie członków / Zarządzanie pseudonimami.
  // UWAGA: plik musi zaczynać się od "(function" – loader robi `return <kod>`.
  // ---------------------------------------------------------------------------

  var V = vendetta;
  var metro = V.metro;
  var patcher = V.patcher;
  var ui = V.ui;
  var storage = V.plugin.storage;
  var findByProps = metro.findByProps;
  var findByName = metro.findByName;
  var findByStoreName = metro.findByStoreName;
  var React = metro.common.React;
  var RN = metro.common.ReactNative;
  var h = React.createElement;

  var DEFAULTS = {
    moveIntervalMs: 1500,
    nickIntervalMs: 800,
    nickMinLen: 8,
    nickMaxLen: 16,
    restoreNick: true,
    returnToChannel: true,
    manualUserId: "",
    manualGuildId: "",
    profileComponent: "",
    debug: false,
  };

  var DEFAULT_PROFILE_COMPONENTS = [
    "UserProfileActions",
    "UserProfileBio",
    "UserProfileConnections",
    "UserProfileHeader",
  ];

  // ---------- pomocnicze ----------
  function log() {
    try {
      if (storage.debug) console.log.apply(console, ["[AdminTask]"].concat([].slice.call(arguments)));
    } catch (e) {}
  }

  function toast(text, icon) {
    try {
      var id = icon ? ui.assets.getAssetIDByName(icon) : undefined;
      ui.toasts.showToast(text, id);
    } catch (e) {
      log(text);
    }
  }

  var storeCache = {};
  function store(name) {
    if (!storeCache[name]) {
      try { storeCache[name] = findByStoreName(name); } catch (e) {}
    }
    return storeCache[name];
  }

  var permsCache;
  function can(permName, target) {
    // "fail open": jeśli nie umiemy sprawdzić, to API i tak odrzuci (403)
    try {
      if (permsCache === undefined) {
        var m = findByProps("Permissions");
        permsCache = (m && m.Permissions) || null;
      }
      var PS = store("PermissionStore");
      if (!permsCache || !permsCache[permName] || !PS || !PS.can || !target) return true;
      return !!PS.can(permsCache[permName], target);
    } catch (e) {
      return true;
    }
  }

  var rest;
  function api() {
    if (!rest) rest = findByProps("getAPIBaseURL", "get");
    return rest;
  }

  function patchMember(guildId, userId, body) {
    return api().patch({ url: "/guilds/" + guildId + "/members/" + userId, body: body });
  }

  function errInfo(e) {
    var b = (e && e.body) || {};
    return {
      status: (e && e.status) || b.status,
      retry: b.retry_after,
      msg: b.message || (e && e.message) || "błąd",
    };
  }

  function sleep(ms) { return new Promise(function (r) { setTimeout(r, ms); }); }
  function rand(a, b) { return a + Math.floor(Math.random() * (b - a + 1)); }
  function num(v, d, min) {
    var n = Number(v);
    return isFinite(n) && n > 0 ? Math.max(min, n) : d;
  }

  // czekanie, które przerywa się od razu po wyłączeniu zadania
  async function wait(t, ms) {
    var end = Date.now() + ms;
    while (t.running && Date.now() < end) {
      await sleep(Math.min(150, Math.max(1, end - Date.now())));
    }
  }

  function randomDigits() {
    var min = Math.min(32, Math.max(1, Math.floor(num(storage.nickMinLen, 8, 1))));
    var max = Math.min(32, Math.max(min, Math.floor(num(storage.nickMaxLen, 16, 1))));
    var len = rand(min, max);
    var s = "";
    for (var i = 0; i < len; i++) s += String(rand(0, 9));
    return s;
  }

  // ---------- dane o graczu / serwerze ----------
  function voiceInfo(userId) {
    try {
      var VS = store("VoiceStateStore");
      var st = VS.getVoiceStateForUser ? VS.getVoiceStateForUser(userId) : null;
      if (!st || !st.channelId) {
        st = null;
        var all = VS.getAllVoiceStates ? VS.getAllVoiceStates() : null;
        if (all) {
          for (var g in all) {
            var s = all[g] && all[g][userId];
            if (s && s.channelId) { st = s; break; }
          }
        }
      }
      if (!st || !st.channelId) return null;
      var ch = store("ChannelStore").getChannel(st.channelId);
      return { channelId: st.channelId, guildId: (ch && ch.guild_id) || st.guildId || null };
    } catch (e) {
      return null;
    }
  }

  function voiceChannels(guildId) {
    var out = [];
    try {
      var r = store("GuildChannelStore").getChannels(guildId);
      var list = (r && r.VOCAL) || [];
      for (var i = 0; i < list.length; i++) {
        var c = (list[i] && list[i].channel) || list[i];
        if (c && c.id) out.push(c);
      }
    } catch (e) {}
    if (!out.length) {
      try {
        var m = store("ChannelStore").getMutableGuildChannelsForGuild(guildId);
        for (var id in m) out.push(m[id]);
      } catch (e) {}
    }
    out = out.filter(function (c) { return c.type === 2; }); // tylko zwykłe kanały głosowe
    var allowed = out.filter(function (c) { return can("CONNECT", c); });
    return allowed.length ? allowed : out;
  }

  function resolveGuild(userId, hint) {
    if (hint) return hint;
    try {
      var sel = store("SelectedGuildStore").getGuildId();
      if (sel) return sel;
    } catch (e) {}
    var v = voiceInfo(userId);
    return (v && v.guildId) || null;
  }

  // ---------- silnik zadań ----------
  var tasks = new Map(); // "move:ID" / "nick:ID" -> zadanie
  var listeners = new Set();
  function notify() {
    listeners.forEach(function (f) { try { f(); } catch (e) {} });
  }
  function keyOf(kind, userId) { return kind + ":" + userId; }
  function isOn(kind, userId) {
    var t = tasks.get(keyOf(kind, userId));
    return !!(t && t.running);
  }

  function finish(t) {
    t.running = false;
    var k = keyOf(t.kind, t.userId);
    if (tasks.get(k) === t) tasks.delete(k);
    notify();
  }

  function start(kind, userId, guildId) {
    var k = keyOf(kind, userId);
    if (tasks.has(k)) return;
    var t = { kind: kind, userId: userId, guildId: guildId, running: true };
    tasks.set(k, t);
    notify();
    var p = kind === "move" ? moveLoop(t) : nickLoop(t);
    p.catch(function (e) { log("pętla zakończona błędem", e); }).then(function () { finish(t); });
  }

  function stop(kind, userId) {
    var t = tasks.get(keyOf(kind, userId));
    if (t) { t.running = false; notify(); }
  }

  function stopAll() {
    tasks.forEach(function (t) { t.running = false; });
    notify();
  }

  function toggle(kind, userId, guildId, on) {
    if (!on) return stop(kind, userId);
    var gid = resolveGuild(userId, guildId);
    if (!gid) return toast("Nie znaleziono serwera – otwórz profil z poziomu serwera.");
    start(kind, userId, gid);
  }

  // --- przerzucanie po kanałach ---
  async function moveLoop(t) {
    var bad = new Set();
    var original = null;
    var warned = false;
    var ok = 0;
    var errors = 0;
    try {
      while (t.running) {
        var vs = voiceInfo(t.userId);
        if (!vs) {
          if (!warned) { toast("Gracz nie jest na kanale głosowym – czekam…"); warned = true; }
          await wait(t, 1000);
          continue;
        }
        warned = false;
        if (!original) original = vs.channelId;
        var gid = vs.guildId || t.guildId;
        t.guildId = gid;

        var pool = voiceChannels(gid).filter(function (c) {
          return c.id !== vs.channelId && !bad.has(c.id);
        });
        if (!pool.length) { toast("Brak dostępnych kanałów głosowych – zatrzymano."); break; }
        var ch = pool[rand(0, pool.length - 1)];

        try {
          await patchMember(gid, t.userId, { channel_id: ch.id });
          ok++;
          errors = 0;
        } catch (e) {
          var i = errInfo(e);
          log("move error", i);
          if (i.status === 429) { await wait(t, (i.retry || 1) * 1000 + 150); continue; }
          if (i.status === 403) {
            bad.add(ch.id);
            if (!ok && bad.size >= 3) { toast("Brak uprawnień do przenoszenia członków."); break; }
            await wait(t, 300);
            continue;
          }
          errors++;
          if (errors >= 8) { toast("Przerwano: " + i.msg); break; }
        }
        await wait(t, num(storage.moveIntervalMs, 1500, 300));
      }
    } finally {
      if (storage.returnToChannel && original && voiceInfo(t.userId)) {
        try { await patchMember(t.guildId, t.userId, { channel_id: original }); } catch (e) {}
      }
    }
  }

  // --- losowy pseudonim ---
  async function nickLoop(t) {
    var gid = t.guildId;
    var known = false;
    var original = null;
    try {
      var m = store("GuildMemberStore").getMember(gid, t.userId);
      if (m) { known = true; original = m.nick || null; }
    } catch (e) {}
    var errors = 0;
    try {
      while (t.running) {
        try {
          await patchMember(gid, t.userId, { nick: randomDigits() });
          errors = 0;
        } catch (e) {
          var i = errInfo(e);
          log("nick error", i);
          if (i.status === 429) { await wait(t, (i.retry || 1) * 1000 + 150); continue; }
          if (i.status === 403) { toast("Brak uprawnień (Zarządzanie pseudonimami / za niska rola)."); break; }
          if (i.status === 404) { toast("Nie znaleziono gracza na serwerze."); break; }
          errors++;
          if (errors >= 8) { toast("Przerwano: " + i.msg); break; }
        }
        await wait(t, num(storage.nickIntervalMs, 800, 250));
      }
    } finally {
      if (storage.restoreNick && known) {
        try { await patchMember(gid, t.userId, { nick: original }); } catch (e) {}
      }
    }
  }

  // ---------- UI ----------
  function Panel(props) {
    var userId = props.userId;
    var forced = useForce();
    var gid = resolveGuild(userId, props.guildId);

    var me = null;
    try { me = store("UserStore").getCurrentUser(); } catch (e) {}
    if (!userId || (me && me.id === userId)) return null;
    if (!gid) return null;

    var guild = null;
    try { guild = store("GuildStore").getGuild(gid); } catch (e) {}
    if (guild && !(can("MOVE_MEMBERS", guild) || can("MANAGE_NICKNAMES", guild))) return null;

    var Forms = (ui.components && ui.components.Forms) || {};

    function row(kind, label, sub) {
      var on = isOn(kind, userId);
      var sw = h(Forms.FormSwitch || RN.Switch, {
        value: on,
        onValueChange: function (v) { toggle(kind, userId, gid, v); },
      });
      if (Forms.FormRow) return h(Forms.FormRow, { key: kind, label: label, subLabel: sub, trailing: sw });
      return h(
        RN.View,
        { key: kind, style: { flexDirection: "row", justifyContent: "space-between", alignItems: "center", padding: 12 } },
        h(RN.Text, { style: { color: "#fff", flex: 1 } }, label),
        sw
      );
    }

    return h(
      Forms.FormSection || RN.View,
      { title: "ADMIN TASK", key: "admintask-" + forced },
      row("move", "Losowe przerzucanie po kanałach", "Co " + num(storage.moveIntervalMs, 1500, 300) + " ms, aż do wyłączenia"),
      row("nick", "Losowy pseudonim (cyfry)", "Co " + num(storage.nickIntervalMs, 800, 250) + " ms, aż do wyłączenia")
    );
  }

  function useForce() {
    var r = React.useReducer(function (x) { return x + 1; }, 0);
    React.useEffect(function () {
      var f = r[1];
      listeners.add(f);
      return function () { listeners.delete(f); };
    }, []);
    return r[0];
  }

  function Settings() {
    V.storage.useProxy(storage);
    var Forms = (ui.components && ui.components.Forms) || {};

    function input(title, key, placeholder, numeric) {
      var props = {
        key: key,
        title: title,
        placeholder: placeholder,
        value: String(storage[key] == null ? "" : storage[key]),
        keyboardType: numeric ? "numeric" : "default",
        onChange: function (v) {
          var val = typeof v === "string" ? v : (v && v.nativeEvent && v.nativeEvent.text) || "";
          storage[key] = numeric ? (val === "" ? "" : Number(val.replace(/[^0-9]/g, ""))) : val;
        },
      };
      if (Forms.FormInput) return h(Forms.FormInput, props);
      return h(RN.TextInput, { key: key, placeholder: title, value: props.value, onChangeText: props.onChange });
    }

    function sw(label, key) {
      var s = h(Forms.FormSwitch || RN.Switch, {
        value: !!storage[key],
        onValueChange: function (v) { storage[key] = v; },
      });
      if (Forms.FormRow) return h(Forms.FormRow, { key: key, label: label, trailing: s });
      return h(RN.View, { key: key, style: { flexDirection: "row", justifyContent: "space-between", padding: 12 } },
        h(RN.Text, { style: { color: "#fff" } }, label), s);
    }

    var Section = Forms.FormSection || RN.View;
    var manual = storage.manualUserId
      ? h(Panel, { userId: String(storage.manualUserId).trim(), guildId: String(storage.manualGuildId || "").trim() || null })
      : null;

    return h(
      RN.ScrollView,
      { style: { flex: 1 } },
      h(Section, { title: "CZASY (ms)", key: "s1" },
        input("Odstęp przerzucania kanałów", "moveIntervalMs", "1500", true),
        input("Odstęp zmiany nicku", "nickIntervalMs", "800", true),
        input("Nick: min. długość", "nickMinLen", "8", true),
        input("Nick: maks. długość (max 32)", "nickMaxLen", "16", true)),
      h(Section, { title: "PO ZATRZYMANIU", key: "s2" },
        sw("Przywróć poprzedni nick", "restoreNick"),
        sw("Wróć na kanał, na którym gracz był", "returnToChannel")),
      h(Section, { title: "STEROWANIE RĘCZNE (gdy profil nie pokazuje panelu)", key: "s3" },
        input("ID gracza", "manualUserId", "np. 123456789012345678", false),
        input("ID serwera (opcjonalnie)", "manualGuildId", "puste = aktualny serwer", false),
        manual),
      h(Section, { title: "ZAAWANSOWANE (wymaga przeładowania)", key: "s4" },
        input("Nazwa komponentu profilu", "profileComponent", "puste = automatycznie", false),
        sw("Debug (loguj nazwy komponentów profilu)", "debug"))
    );
  }

  // ---------- wstrzyknięcie w widok profilu ----------
  function userIdFrom(p) {
    return (p && (p.userId || (p.user && p.user.id) || p.userID || (p.profile && p.profile.userId))) || null;
  }
  function guildFrom(p) {
    return (p && (p.guildId || (p.guild && p.guild.id) || (p.channel && p.channel.guild_id))) || null;
  }
  function inject(ret, props) {
    var uid = userIdFrom(props);
    if (!uid || ret == null) return ret;
    return h(React.Fragment, null, ret, h(Panel, { key: "admintask", userId: uid, guildId: guildFrom(props) }));
  }

  function nameOf(t) {
    if (!t) return "";
    if (typeof t === "string") return t;
    return t.displayName || t.name ||
      (t.type && (t.type.displayName || t.type.name)) ||
      (t.render && (t.render.displayName || t.render.name)) || "";
  }

  var unpatches = [];
  var locked = null;
  var seen = {};

  function installProfilePatch() {
    var override = String(storage.profileComponent || "").trim();
    var viaJsx = !!override;

    if (!override) {
      for (var i = 0; i < DEFAULT_PROFILE_COMPONENTS.length; i++) {
        var name = DEFAULT_PROFILE_COMPONENTS[i];
        try {
          var mod = findByName(name, false);
          if (mod && typeof mod.default === "function") {
            unpatches.push(patcher.after("default", mod, function (args, ret) { return inject(ret, args[0]); }));
            log("załatano po nazwie:", name);
            break;
          }
        } catch (e) {}
      }
      if (!unpatches.length) viaJsx = true;
    }

    // plan B: skan elementów tworzonych przez jsx-runtime
    var names = override ? [override] : DEFAULT_PROFILE_COMPONENTS;
    var jsx = null;
    try { jsx = findByProps("jsx", "jsxs"); } catch (e) {}
    if (jsx && (viaJsx || storage.debug)) {
      var hook = function (args, ret) {
        try {
          var type = args[0];
          if (!type || typeof type === "string") return;
          var n = nameOf(type);
          if (!n) return;
          if (storage.debug && /profile/i.test(n) && !seen[n]) {
            seen[n] = 1;
            console.log("[AdminTask] komponent profilu:", n, "props:", Object.keys(args[1] || {}).join(","));
          }
          if (!viaJsx) return;
          if (locked ? n !== locked : names.indexOf(n) === -1) return;
          if (!userIdFrom(args[1])) return;
          locked = n;
          return inject(ret, args[1]);
        } catch (e) {}
      };
      ["jsx", "jsxs"].forEach(function (fn) {
        if (typeof jsx[fn] === "function") unpatches.push(patcher.after(fn, jsx, hook));
      });
      log("załatano jsx-runtime, szukam:", names.join(", "));
    }
  }

  // ---------- cykl życia ----------
  return {
    default: {
      onLoad: function () {
        for (var k in DEFAULTS) if (storage[k] === undefined) storage[k] = DEFAULTS[k];
        installProfilePatch();
      },
      onUnload: function () {
        stopAll();
        unpatches.forEach(function (u) { try { u(); } catch (e) {} });
        unpatches = [];
        locked = null;
      },
      settings: Settings,
    },
  };
})()
