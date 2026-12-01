(function () {
  const reasons = {
    reason_nudity: "Uygunsuz içerik",
    reason_harass: "Taciz",
    reason_fake: "Sahte profil",
    reason_spam: "Spam",
    reason_other: "Diğer",
  };
  const kinds = {
    register: "Üye oldu",
    login: "Giriş",
    logout: "Çıkış",
    report: "Rapor",
    ban: "Engellendi",
    unban: "Engel açıldı",
    host_apply: "Yayıncı başvurusu",
    host_approve: "Yayıncı onay",
    host_reject: "Yayıncı red",
    host_revoke: "Yayıncı iptal",
    host_cancel: "Başvuru geri çekildi",
  };
  const storeKey = "chatapp_admin_key";
  let data = { events: [], users: [], reports: [], online: [] };
  let tab = "events";

  function $(id) { return document.getElementById(id); }
  function esc(value) {
    return String(value || "").replace(/[&<>"'`]/g, function (ch) {
      return ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;", "`": "&#96;" })[ch];
    });
  }
  function when(ts) {
    if (!ts) return "—";
    return new Date(ts * 1000).toLocaleString("tr-TR");
  }
  function key() {
    return sessionStorage.getItem(storeKey) || "";
  }
  function headers() {
    return { "X-Admin-Key": key(), "Content-Type": "application/json" };
  }
  function person(id, name, username) {
    const handle = username ? "@" + username : "";
    return '<div class="name">' + esc(name || id) + "</div>" +
      '<div class="id">' + esc(handle) + (handle ? " · " : "") + esc(id) + "</div>";
  }

  async function load() {
    const res = await fetch("/v1/admin/panel", { headers: headers() });
    if (!res.ok) throw new Error("unauthorized");
    data = await res.json();
    $("stamp").textContent = "Son yenileme " + new Date().toLocaleTimeString("tr-TR");
    const onlineIds = data.online || [];
    $("nOnline").textContent = onlineIds.length;
    const byId = {};
    (data.users || []).forEach(function (row) { byId[row.id] = row; });
    $("onlineNames").textContent = onlineIds.length
      ? onlineIds.map(function (id) {
          const row = byId[id];
          return row ? (row.name || row.username || id) : id;
        }).join(", ")
      : "kimse yok";
    $("nUsers").textContent = (data.users || []).length;
    $("nReports").textContent = (data.reports || []).length;
    $("nHosts").textContent = (data.users || []).filter(function (row) {
      return Number(row.host_pending) === 1;
    }).length;
    render();
  }

  function render() {
    $("tab-events").classList.toggle("hidden", tab !== "events");
    $("tab-users").classList.toggle("hidden", tab !== "users");
    $("tab-reports").classList.toggle("hidden", tab !== "reports");
    $("tab-hosts").classList.toggle("hidden", tab !== "hosts");
    document.querySelectorAll(".tabs button").forEach(function (btn) {
      btn.classList.toggle("on", btn.getAttribute("data-tab") === tab);
    });
    $("events").innerHTML = (data.events || []).map(function (row) {
      const kind = row.kind || "";
      return "<tr><td>" + esc(when(row.created_at)) + "</td>" +
        '<td><span class="chip ' + esc(kind) + '">' + esc(kinds[kind] || kind) + "</span></td>" +
        "<td>" + person(row.user_id, row.user_name, row.username) + "</td>" +
        "<td>" + esc(row.detail) + "</td></tr>";
    }).join("") || '<tr><td colspan="4" class="muted">Kayıt yok</td></tr>';

    const q = ($("q").value || "").trim().toLowerCase();
    const online = {};
    (data.online || []).forEach(function (id) { online[id] = true; });
    $("users").innerHTML = (data.users || []).filter(function (row) {
      if (!q) return true;
      return [row.name, row.email, row.username, row.id, row.city, row.country]
        .join(" ").toLowerCase().indexOf(q) >= 0;
    }).map(function (row) {
      const banned = Number(row.banned) === 1;
      const live = online[row.id] ? " · çevrimiçi" : "";
      const btn = banned
        ? '<button class="ok" data-ban="' + esc(row.id) + '" data-on="0">Engeli aç</button>'
        : '<button class="danger" data-ban="' + esc(row.id) + '" data-on="1">Engelle</button>';
      return '<tr class="' + (banned ? "row-ban" : "") + '"><td>' +
        person(row.id, row.name, row.username) +
        (banned ? ' <span class="chip ban">engel</span>' : "") +
        (live ? '<div class="muted">' + live + "</div>" : "") +
        "</td><td class=\"wide\">" + esc(row.email) + "</td>" +
        '<td class="wide">' + esc([row.city, row.country].filter(Boolean).join(" · ")) + "</td>" +
        "<td>" + esc(when(row.created_at)) + "</td>" +
        '<td class="actions">' + btn + "</td></tr>";
    }).join("") || '<tr><td colspan="5" class="muted">Üye yok</td></tr>';

    $("reports").innerHTML = (data.reports || []).map(function (row) {
      return "<tr><td>" + esc(when(row.created_at)) + "</td>" +
        "<td>" + person(row.target_id, row.target_name, "") + "</td>" +
        "<td>" + esc(reasons[row.reason] || row.reason) + "</td>" +
        "<td>" + person(row.reporter_id, row.reporter_name, row.reporter_username) + "</td>" +
        '<td class="actions"><button class="danger" data-ban="' + esc(row.target_id) + '" data-on="1">Engelle</button></td></tr>';
    }).join("") || '<tr><td colspan="5" class="muted">Rapor yok</td></tr>';

    const hostRows = (data.users || []).filter(function (row) {
      return Number(row.host) === 1 || Number(row.host_pending) === 1;
    }).sort(function (a, b) {
      const ap = Number(a.host_pending) === 1 ? 0 : 1;
      const bp = Number(b.host_pending) === 1 ? 0 : 1;
      if (ap !== bp) return ap - bp;
      return Number(b.host_applied_at || 0) - Number(a.host_applied_at || 0);
    });
    $("hosts").innerHTML = hostRows.map(function (row) {
      const pending = Number(row.host_pending) === 1;
      const approved = Number(row.host) === 1;
      const status = pending
        ? '<span class="chip host_pending">onay bekliyor</span>'
        : '<span class="chip host_on">yayıncı</span>';
      const actions = pending
        ? '<button class="ok" data-host="' + esc(row.id) + '" data-on="1">Onayla</button> ' +
          '<button class="danger" data-host="' + esc(row.id) + '" data-on="0">Reddet</button>'
        : approved
          ? '<button class="ghost" data-host="' + esc(row.id) + '" data-on="0">Yayını kapat</button>'
          : "";
      return "<tr><td>" + person(row.id, row.name, row.username) + "</td>" +
        '<td class="wide">' + esc(row.email) + "</td>" +
        "<td>" + status + "</td>" +
        "<td>" + esc(when(row.host_applied_at)) + "</td>" +
        '<td class="actions">' + actions + "</td></tr>";
    }).join("") || '<tr><td colspan="5" class="muted">Başvuru yok</td></tr>';
  }

  async function ban(id, on) {
    const res = await fetch("/v1/admin/ban", {
      method: "POST",
      headers: headers(),
      body: JSON.stringify({ id: id, on: on === "1" }),
    });
    if (!res.ok) {
      alert("İşlem olmadı");
      return;
    }
    await load();
  }

  async function setHost(id, on) {
    const res = await fetch("/v1/admin/host", {
      method: "POST",
      headers: headers(),
      body: JSON.stringify({ id: id, on: on === "1" }),
    });
    if (!res.ok) {
      alert("İşlem olmadı");
      return;
    }
    await load();
  }

  function showApp() {
    $("gate").classList.add("hidden");
    $("app").classList.remove("hidden");
  }

  $("enter").onclick = async function () {
    $("gateErr").textContent = "";
    sessionStorage.setItem(storeKey, $("key").value.trim());
    try {
      await load();
      showApp();
    } catch (err) {
      sessionStorage.removeItem(storeKey);
      $("gateErr").textContent = "Anahtar kabul edilmedi.";
    }
  };
  $("out").onclick = function () {
    sessionStorage.removeItem(storeKey);
    location.reload();
  };
  document.querySelectorAll(".tabs button").forEach(function (btn) {
    btn.onclick = function () {
      tab = btn.getAttribute("data-tab");
      render();
    };
  });
  $("q").oninput = render;
  document.body.addEventListener("click", function (ev) {
    const hostBtn = ev.target.closest("[data-host]");
    if (hostBtn) {
      setHost(hostBtn.getAttribute("data-host"), hostBtn.getAttribute("data-on"));
      return;
    }
    const btn = ev.target.closest("[data-ban]");
    if (!btn) return;
    ban(btn.getAttribute("data-ban"), btn.getAttribute("data-on"));
  });

  if (key()) {
    load().then(showApp).catch(function () {
      sessionStorage.removeItem(storeKey);
    });
  }
  setInterval(function () {
    if (key() && !$("app").classList.contains("hidden")) load().catch(function () {});
  }, 4000);
})();
