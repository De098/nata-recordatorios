/* Accesibilidad (13-dic-2026, D). Archivo IGUAL en todas las apps Nata. Dos cosas:
   1) Para quien usa el lector de pantalla del móvil (TalkBack). No hay que activar nada en la app: se arregla la página
      para que se lea bien.
      Accesible.reglas({
        botones:  ["selector"…]                       lo que se toca sin ser un botón de verdad → se lee como botón
        pulsados: [["selector", "clase"]…]            botones de elegir: dice cuál está elegido
        abiertos: [["selector", "clase", "padre"]…]   desplegables: dice si está abierto (la clase la lleva «padre» o él mismo)
        mandos:   [["selector", "panel"]…]            botones que enseñan o esconden un panel: dice si está abierto
        ventanas: [["selector", "nombre"]…]           pantallas que tapan a las demás sin ser role="dialog"
      })
      Y siempre, en cualquier ventana (role="dialog"): se lee su título al abrirla, lo de detrás no se lee
      y al cerrarla se vuelve al botón que la abrió.
   2) Ajustes → Accesibilidad: ventana propia, como «Acerca de», con el tamaño de la letra (los botones son de aspecto.js).
      Accesible.ajustes(tr) pone la fila encima de «Acerca de»; Accesible.cerrar() la cierra (para el botón de atrás).
   Recordatorios usa solo la parte 1: su ventana está en menu.js. */
"use strict";
(function () {
  const TXT = {
    es: { titulo: "Accesibilidad", anterior: "Anterior", siguiente: "Siguiente", anio: "Año", linea: "Línea de la nota" },
    en: { titulo: "Accessibility", anterior: "Previous", siguiente: "Next", anio: "Year", linea: "Note line" },
    fr: { titulo: "Accessibilité", anterior: "Précédent", siguiente: "Suivant", anio: "Année", linea: "Ligne de la note" },
    ca: { titulo: "Accessibilitat", anterior: "Anterior", siguiente: "Següent", anio: "Any", linea: "Línia de la nota" },
    de: { titulo: "Bedienungshilfen", anterior: "Zurück", siguiente: "Weiter", anio: "Jahr", linea: "Notizzeile" },
    it: { titulo: "Accessibilità", anterior: "Precedente", siguiente: "Successivo", anio: "Anno", linea: "Riga della nota" },
    pt: { titulo: "Acessibilidade", anterior: "Anterior", siguiente: "Seguinte", anio: "Ano", linea: "Linha da nota" },
  };
  const texto = k => (TXT[(document.documentElement.lang || "es").slice(0, 2)] || TXT.en)[k];
  // persona dentro de un círculo, con el trazo fino de los demás iconos de Ajustes
  const ICONO = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' +
    '<circle cx="12" cy="12" r="9"/><path d="M12 7.2h.01M8 10.2l4 .8 4-.8M12 11v3M10 17.5l2-3.5 2 3.5"/></svg>';

  const ESTILO = `
.solo-lector { position: absolute !important; width: 1px !important; height: 1px !important; min-width: 0 !important; min-height: 0 !important;
  margin: 0 !important; padding: 0 !important; border: 0 !important; overflow: hidden !important; clip-path: inset(50%) !important; white-space: nowrap !important; }
[data-acc-foco]:focus { outline: none; }
#accdlg { position: fixed; top: 0; right: 0; bottom: 0; left: 0; z-index: 2002; background: rgba(0,0,0,.45); display: flex; align-items: center;
  justify-content: center; padding: calc(16px + env(safe-area-inset-top)) 20px calc(16px + env(safe-area-inset-bottom)); }
#accdlg[hidden] { display: none; }
#accdlg .acc-caja { background: var(--fondo); color: var(--texto); width: 100%; max-width: 420px; max-height: 100%; overflow-y: auto; border-radius: 16px;
  box-sizing: border-box; padding: 18px 16px 16px; box-shadow: 0 10px 40px rgba(0,0,0,.35); }
#accdlg h2 { margin: 0 4px 12px; font-size: 1.3rem; font-weight: 800; color: var(--texto); text-align: left; }
#accdlg .agrupo { background: var(--tarjeta); border-radius: 14px; padding: 0 8px; }
#accdlg .acampo > span, #accdlg .anota { margin-left: 6px; }
html #accdlg .agrupo .aseg { padding: 4px 2px; gap: 2px; grid-auto-columns: auto; justify-content: stretch; }
html #accdlg .agrupo .aseg button { padding-left: 2px; padding-right: 2px; }
html #accdlg .agrupo .aseg small { overflow-wrap: normal; word-break: normal; }
#accdlg #acccerrar { width: 100%; min-height: 48px; margin: 16px 0 0; border-radius: 24px; border: 0; }`;

  const $$ = (s, n) => [...(n || document).querySelectorAll(s)];
  const poner = (e, a, v) => { if (e.getAttribute(a) !== String(v)) e.setAttribute(a, v); };
  const seVe = e => e.isConnected && e.getClientRects().length > 0 && getComputedStyle(e).visibility !== "hidden";

  // ---------- botones que no lo eran, elegidos y desplegables ----------
  const R = { botones: [], pulsados: [], abiertos: [], mandos: [], ventanas: [] };
  const TOCABLE = "button, a[href], select, summary, label, [role=button], [tabindex]";
  function boton(e) {
    if (/^(BUTTON|A|INPUT|SELECT)$/.test(e.tagName)) return;
    poner(e, "role", "button"); poner(e, "tabindex", "0");
    e.dataset.accBoton = "1";
  }
  // Intro y espacio pulsan los que no son botones de verdad (con teclado o mando)
  document.addEventListener("keydown", ev => {
    if ((ev.key !== "Enter" && ev.key !== " ") || ev.defaultPrevented) return;
    const e = ev.target;
    if (!e || !e.dataset || (!e.dataset.accBoton && !e.hasAttribute("data-boton"))) return;
    ev.preventDefault(); e.click();
  });

  // ---------- ventanas ----------
  let pila = [];        // abiertas, la de encima la última: { caja, abre, tit }
  let ultimo = null;    // lo último que se ha tocado: { e, donde, n } (donde = su fila [data-id], por si la lista se vuelve a pintar)
  let volver = null;    // al cerrar una ventana: { u, hasta } → devolver el foco (la lista puede tardar un poco en pintarse)
  const tocables = n => $$(TOCABLE, n);
  document.addEventListener("click", ev => {
    const t = ev.target, e = t && t.closest ? t.closest(TOCABLE) : null, f = e && e.closest("[data-id]");
    ultimo = e && { e, id: e.id, donde: f && f.dataset.id, n: f ? (f === e ? -1 : tocables(f).indexOf(e)) : -1 };
    volver = null;
  }, true);
  function buscar(u) {
    if (!u) return null;
    if (seVe(u.e)) return u.e;
    if (u.id) return document.getElementById(u.id);
    const f = u.donde && document.querySelector('[data-id="' + CSS.escape(u.donde) + '"]');
    return f ? (u.n < 0 ? f : tocables(f)[u.n]) : null;
  }
  const TITULO = "h1, h2, .acab b, .acab:not(:has(b, h2)), .dlg-tit, .acerca-nom, .aanom";
  const titulo = caja => $$(TITULO, caja).find(seVe) || null;
  function nombrar(caja, nombre) {
    if (nombre) { poner(caja, "aria-label", nombre); return; }
    if (caja.hasAttribute("aria-label") && !caja.dataset.accNombre) return;
    const de = caja.getAttribute("aria-labelledby");
    if (de && document.getElementById(de)) return;
    const t = titulo(caja);
    if (t && caja.dataset.accNombre) { caja.removeAttribute("aria-label"); delete caja.dataset.accNombre; }
    if (!t) {   // un menú sin título: se llama como el botón que lo abrió
      const b = ultimo && ultimo.e, n = b && !caja.contains(b) && (b.getAttribute("aria-label") || b.textContent.trim());
      if (n) { caja.dataset.accNombre = "1"; poner(caja, "aria-label", n); } return;
    }
    if (!t.id) t.id = "acc-tit-" + (++nombrar.n);
    poner(caja, "aria-labelledby", t.id);
  }
  nombrar.n = 0;
  function tituloDe(caja) { const de = caja.getAttribute("aria-labelledby"); const t = de && document.getElementById(de); return t && caja.contains(t) && seVe(t) ? t : titulo(caja); }
  function enfocar(caja) {
    if (caja.contains(document.activeElement)) return;   // la página ya ha puesto el foco en un campo
    const e = tituloDe(caja) || caja;
    if (!e.matches("button, a, input, select, textarea, [tabindex]")) e.setAttribute("tabindex", "-1");
    e.dataset.accFoco = "1";
    try { e.focus({ preventScroll: true }); } catch (x) {}
  }
  // lo que queda detrás de la ventana de encima no se lee (los avisos de abajo, sí)
  function tapar(caja) {
    const quiero = new Set();
    for (let n = caja; n && n !== document.body && n.parentElement; n = n.parentElement)
      for (const h of n.parentElement.children)
        if (h !== n && !/^(SCRIPT|STYLE|LINK|TEMPLATE)$/.test(h.tagName) && !h.matches("[role=status], [role=alert], [role=menu], [aria-live]")) quiero.add(h);
    for (const e of $$("[data-acc-tapado]")) if (!quiero.has(e)) { e.removeAttribute("aria-hidden"); delete e.dataset.accTapado; }
    for (const e of quiero) if (!e.hasAttribute("aria-hidden")) { e.setAttribute("aria-hidden", "true"); e.dataset.accTapado = "1"; }
  }
  function mirarVentanas() {
    for (const [s, n] of R.ventanas) for (const e of $$(s)) { poner(e, "role", "dialog"); poner(e, "aria-modal", "true"); if (n) nombrar(e, n); }
    const abiertas = $$("[role=dialog], [role=alertdialog]").filter(seVe);
    const cerradas = pila.filter(v => !abiertas.includes(v.caja));
    pila = pila.filter(v => abiertas.includes(v.caja));
    let nueva = false;
    for (const caja of abiertas) if (!pila.some(v => v.caja === caja)) {
      pila.push({ caja, abre: ultimo, tit: "" }); nueva = true;
    }
    for (const v of pila) nombrar(v.caja);
    const top = pila[pila.length - 1];
    tapar(top ? top.caja : null);
    const perdido = () => { const a = document.activeElement; return !a || a === document.body || !seVe(a); };
    if (nueva) volver = null;
    else if (cerradas.length) volver = { u: cerradas[0].abre, hasta: Date.now() + 1500 };
    if (volver && Date.now() > volver.hasta) volver = null;
    if (volver && perdido()) {   // de vuelta al botón que la abrió (nunca a un campo: saldría el teclado)
      const e = buscar(volver.u);
      if (e && seVe(e) && !e.matches("label, select") && !e.closest("[aria-hidden=true]")) try { e.focus({ preventScroll: true }); } catch (x) {}
    }
    if (top) {   // recién abierta, o la misma ventana con otra cosa dentro (otro título)
      const t = tituloDe(top.caja), txt = t ? t.textContent : "";
      if (nueva || (txt !== top.tit && perdido())) enfocar(top.caja);
      top.tit = txt;
    }
  }

  function repasar() {
    for (const s of R.botones) $$(s).forEach(boton);
    for (const [s, c] of R.pulsados) for (const e of $$(s)) poner(e, "aria-pressed", e.classList.contains(c));
    for (const [s, c, padre] of R.abiertos) for (const e of $$(s)) poner(e, "aria-expanded", (padre ? e.closest(padre) : e).classList.contains(c));
    for (const [s, p] of R.mandos) { const m = document.querySelector(p); if (m) for (const e of $$(s)) poner(e, "aria-expanded", seVe(m)); }
    mirarVentanas();
  }
  // se repasa solo cuando cambia la página, como mucho una vez cada 80 ms
  let pend = 0;
  const pronto = () => { if (!pend) pend = setTimeout(() => { pend = 0; repasar(); }, 80); };
  function empezar() {
    const st = document.createElement("style"); st.textContent = ESTILO; document.head.append(st);
    new MutationObserver(pronto).observe(document.body, { subtree: true, childList: true, attributes: true, attributeFilter: ["class", "hidden"] });
    pronto();
  }
  if (document.body && document.readyState !== "loading") empezar(); else document.addEventListener("DOMContentLoaded", empezar);

  // ---------- Ajustes → Accesibilidad ----------
  const cerrar = () => { const d = document.getElementById("accdlg"); if (!d || d.hidden) return false; d.hidden = true; return true; };
  function ajustes(tr) {
    const acerca = document.getElementById("ajacerca"); if (!acerca || document.getElementById("ajacc")) return;
    acerca.insertAdjacentHTML("beforebegin", '<button type="button" class="acampo aboton" id="ajacc"><span class="aacerca-nom"><span class="aico">' + ICONO +
      "</span><span>" + texto("titulo") + "</span></span><em></em></button>");
    const d = document.createElement("div"); d.id = "accdlg"; d.hidden = true;
    d.innerHTML = '<div class="acc-caja" role="dialog" aria-modal="true" aria-labelledby="acctit"><h2 id="acctit">' + texto("titulo") + '</h2><div id="accletra"></div>' +
      '<button type="button" class="primario" id="acccerrar">' + tr("cerrar") + "</button></div>";
    document.body.append(d);
    document.getElementById("ajacc").onclick = () => {
      const l = document.getElementById("accletra");
      l.innerHTML = Aspecto.letraHtml(tr); Aspecto.enlazar(l);
      d.hidden = false; if (typeof window.ponerZoom === "function") window.ponerZoom();
    };
    document.getElementById("acccerrar").onclick = cerrar;
    d.addEventListener("click", e => { if (e.target === d) cerrar(); });
    window.addEventListener("keydown", e => { if (e.key === "Escape" && cerrar()) { e.stopImmediatePropagation(); e.preventDefault(); } }, true);
  }

  window.Accesible = {
    reglas(r) { for (const k in r) R[k].push(...r[k]); pronto(); },
    ajustes, cerrar, texto, ICONO,
  };
})();
