(() => {
  const C = window.Capacitor;
  if (!C || !C.isNativePlatform()) return;
  const N = C.Plugins.MediaBridge || C.registerPlugin("MediaBridge");

  /* 1. Android WebView has no Media Session: forward the app's calls to Android */
  const handlers = {};
  let playing = false, position = 0, duration = 0, meta = null;
  const pushState = () => N.state({ playing, position });
  const pushMeta = () => meta && N.metadata({ title: meta.title, artist: meta.artist,
    album: meta.album, art: meta.artwork?.[0]?.src || "", duration });
  window.MediaMetadata = function (m) { Object.assign(this, m); };
  Object.defineProperty(navigator, "mediaSession", { configurable: true, value: {
    set metadata(m) { meta = m; pushMeta(); },
    set playbackState(s) { playing = s === "playing"; pushState(); },
    setActionHandler(a, f) { handlers[a] = f; },
    setPositionState(p) {
      position = p.position || 0;
      if (p.duration !== duration) { duration = p.duration; pushMeta(); }
      pushState();
    }
  }});
  N.addListener("control", e => handlers[e.action]?.(e));

  /* 2. Full backup: songs, covers, names, artists, playlists, settings */
  const DBS = [["miniature-songs", "songs", "id"], ["miniature-ov", "o", "k"]];
  const open = ([db, store, key]) => new Promise((ok, no) => {
    const r = indexedDB.open(db, 1);
    r.onupgradeneeded = () => r.result.createObjectStore(store, { keyPath: key });
    r.onsuccess = () => ok(r.result); r.onerror = () => no(r.error);
  });
  const run = async (d, mode, fn) => {
    const db = await open(d);
    return new Promise((ok, no) => {
      const t = db.transaction(d[1], mode), q = fn(t.objectStore(d[1]));
      t.oncomplete = () => { db.close(); ok(q.result); }; t.onerror = () => no(t.error);
    });
  };
  const dataURL = blob => new Promise((ok, no) => {
    const r = new FileReader(); r.onload = () => ok(r.result); r.onerror = no; r.readAsDataURL(blob);
  });
  const enc = (k, v) => ArrayBuffer.isView(v) ? { __ta: v.constructor.name, v: Array.from(v) } : v;
  const dec = (k, v) => v && v.__ta ? new window[v.__ta](v.v) : v;
  const write = async obj => {
    const s = JSON.stringify(obj, enc) + "\n";
    for (let i = 0; i < s.length; i += 524288) await N.backupWrite({ text: s.slice(i, i + 524288) });
  };
  async function backup() {
    const name = "miniature-backup-" + Date.now() + ".jsonl";
    await N.backupStart({ name });
    const settings = {};
    Object.keys(localStorage).filter(k => k.startsWith("mini."))
      .forEach(k => settings[k] = localStorage.getItem(k));
    await write({ settings });
    for (let d = 0; d < DBS.length; d++) {
      for (const key of await run(DBS[d], "readonly", s => s.getAllKeys())) {
        const rec = await run(DBS[d], "readonly", s => s.get(key));
        if (rec.file) rec.file = { data: await dataURL(rec.file), name: rec.file.name,
          type: rec.file.type, lm: rec.file.lastModified };
        await write({ d, rec });
      }
    }
    await N.backupEnd();
    alert("Backup saved: " + name);
  }
  async function restore(file) {
    const reader = file.stream().pipeThrough(new TextDecoderStream()).getReader();
    let parts = [];
    const line = async text => {
      if (!text) return;
      const o = JSON.parse(text, dec);
      if (o.settings) return Object.entries(o.settings).forEach(([k, v]) => localStorage.setItem(k, v));
      const f = o.rec.file;
      if (f) o.rec.file = new File([await (await fetch(f.data)).blob()], f.name,
        { type: f.type, lastModified: f.lm });
      await run(DBS[o.d], "readwrite", s => s.put(o.rec));
    };
    for (;;) {
      const { value, done } = await reader.read();
      if (done) break;
      const bits = value.split("\n");
      parts.push(bits.shift());
      for (const b of bits) { await line(parts.join("")); parts = [b]; }
    }
    await line(parts.join(""));
    location.reload();
  }

  /* 3. Take over the existing Export and Import buttons */
  document.addEventListener("click", e => {
    const a = e.target.closest("[data-act]")?.dataset.act;
    if (a !== "expt" && a !== "impt") return;
    e.stopImmediatePropagation(); e.preventDefault();
    const fail = x => alert("Failed: " + (x.message || x));
    if (a === "expt") return backup().catch(fail);
    const i = document.createElement("input");
    i.type = "file";
    i.onchange = () => restore(i.files[0]).catch(fail);
    i.click();
  }, true);
})();
