(function () {
  // Revisa como máximo 20 veces (unos 10 min) y solo con la pestaña visible:
  // los invitados de un salón suelen compartir la misma IP pública y el límite por IP.
  var key = "cabina360-revisiones:" + window.location.pathname;
  var count = 0;
  try { count = parseInt(window.sessionStorage.getItem(key) || "0", 10) || 0; } catch (error) {}
  if (count >= 20) return;
  document.getElementById("auto-check").hidden = false;
  function tick() {
    if (document.visibilityState !== "visible") { window.setTimeout(tick, 30000); return; }
    try { window.sessionStorage.setItem(key, String(count + 1)); } catch (error) {}
    window.location.reload();
  }
  // La primera revisión es pronto: el QR se muestra en cuanto el operador acepta, mientras el video
  // termina de subirse. Después, cada 30 s.
  window.setTimeout(tick, count === 0 ? 10000 : 30000);
})();
