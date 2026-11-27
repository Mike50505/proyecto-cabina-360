(function () {
  var button = document.getElementById("share-button");
  var status = document.getElementById("share-status");
  var canShare = typeof navigator.share === "function";
  var canCopy = navigator.clipboard && typeof navigator.clipboard.writeText === "function";
  if (!canShare && !canCopy) return;
  button.hidden = false;
  if (!canShare) button.lastChild.textContent = "Copiar enlace";
  button.addEventListener("click", function () {
    var url = window.location.href;
    if (canShare) {
      navigator.share({ title: document.title, url: url }).catch(function () {});
      return;
    }
    navigator.clipboard.writeText(url).then(function () {
      status.textContent = "Enlace copiado.";
    }, function () {
      status.textContent = "No se pudo copiar. Copia el enlace desde la barra del navegador.";
    });
  });
})();
