/* Menú común de Calendario y Notas.
   - Sin menú en el logo (desde la 0.7): botones a la vista en la barra de arriba, como en las demás apps Nata:
     calendario → Notas (logo-notas.svg) · lupa · Ajustes (rueda) · ⋮ (vistas e «Ir a hoy», en la página);
     notas → Calendario (logo.svg) · lupa · Ajustes · ⋮ (candados, borrar varias y ordenar, en la página). Este archivo pone los iconos y los enlaces (.vistas [data-ir], #bajustes).
     Exportar / Importar (copia de seguridad) están en Ajustes, en «Copia de seguridad».
   - Tema: claro u oscuro elegido a mano (localStorage «tema»); sin elegir, el del sistema.
     Pone <html data-tema="claro|oscuro">; las páginas pintan el oscuro con :root[data-tema="oscuro"].
   - En la app Android avisa a la app (Recordatorios.tema) para que la barra de estado vaya a juego.
   Se carga en <head> SIN defer, para que no se vea un parpadeo de color al abrir. */
(function () {
  "use strict";
  const html = document.documentElement;
  // 10-nov (D): con la letra de Android más grande, agrandar TODO a la vez (como una lupa) en vez de solo la letra,
  // así no se descuadra. Tope 1,3 para que en móviles con letra enorme no quede la pantalla demasiado estrecha.
  // Ajustes guardados en este móvil (ver AJUSTES más abajo). Uso en las páginas: ajustes.leer("aviso"); al cambiar llega el evento «ajustes».
  const AJ_DEF = {letra: 1, aviso: 1440, numsemana: false, lunasol: false, verhechos: true, alfinal: true, festivos: true, festPais: "", festRegion: "", sonidos: false};
  const ajLeer = () => { try { return Object.assign({}, AJ_DEF, JSON.parse(localStorage.getItem("ajustes") || "{}")); } catch (e) { return Object.assign({}, AJ_DEF); } };
  const ajAvisar = k => { if (!k || k === "letra") ponerZoom(); window.dispatchEvent(new CustomEvent("ajustes", {detail: k})); };
  window.ajustes = {
    leer: k => ajLeer()[k],
    poner(k, v) { const a = ajLeer(); a[k] = v; try { localStorage.setItem("ajustes", JSON.stringify(a)); } catch (e) {} ajAvisar(k); },
  };
  window.addEventListener("storage", ev => { if (ev.key === "ajustes") ajAvisar(null); });   // cambiado en la otra página
  // y además el tamaño elegido en Ajustes (0,9 a 1,3) multiplica a la de Android; tope total 1,6.
  let zoomAndroid = 1;
  try { const z = Math.min(1.3, Number(window.Recordatorios.escala()) || 1); if (z > 1.01) zoomAndroid = z; } catch (e) {}
  // Para que el calendario no se descuadre: nunca menos de 300 px de ancho útil, y por debajo de 360 se pone
  // <html class="estrecho"> para que las páginas aprieten la barra de arriba (ver cal.html).
  function ponerZoom() {
    let z = Math.min(1.6, zoomAndroid * (Number(ajLeer().letra) || 1));
    const ancho = window.innerWidth || 0;
    if (z > 1 && ancho) z = Math.max(1, Math.min(z, ancho / 300));
    html.style.zoom = Math.abs(z - 1) > .01 ? z : "";
    html.classList.toggle("estrecho", !!ancho && ancho / z < 360);
  }
  ponerZoom();
  window.addEventListener("resize", ponerZoom);
  // 10-nov (D): con una ventana abierta (Ajustes, menú, editar, elegir mes…) lo de debajo no se mueve.
  { const st = document.createElement("style");
    const CAPAS = "#mfondo:not([hidden]), #afondo:not([hidden]), #bfondo:not([hidden]), #gfondo, #editar:not([hidden]), #selmes:not([hidden]), #selsem:not([hidden]), #editor.abierto, #dlg.abierto";
    st.textContent = `html:has(${CAPAS}), html:has(${CAPAS}) body { overflow: hidden; overscroll-behavior: none; }
#acaja, #editar .caja, #selmes .caja, #selsem .caja, #editor .cuerpo { overscroll-behavior: contain; }`;
    document.head.append(st); }
  // 6-dic (D): aviso ABAJO que se va solo, IGUAL en todas las Nata (Archivos, Cartera, Encendido…): window.avisar(texto).
  // Lo que antes salía en #msj (texto suelto bajo el calendario o las notas) y los avisos de Android de la app salen aquí.
  { const st = document.createElement("style");
    st.textContent = `#avisoabajo { position: fixed; left: 16px; right: 16px; bottom: calc(24px + env(safe-area-inset-bottom)); max-width: 528px; margin: 0 auto;
  background: var(--texto); color: var(--fondo); border-radius: 14px; padding: 12px 16px; font-weight: 700; font-size: 1rem; line-height: 1.4;
  text-align: center; white-space: pre-line; z-index: 9500; pointer-events: none; transition: opacity .2s; }
#avisoabajo.fuera { opacity: 0; }
#msj { display: none !important; }`;
    document.head.append(st);
    let tAv = 0;
    window.avisar = function (texto) {
      texto = String(texto || "").trim(); if (!texto) return;
      let a = document.getElementById("avisoabajo");
      if (!a) { a = document.createElement("div"); a.id = "avisoabajo"; a.className = "fuera"; a.setAttribute("role", "status"); document.body.append(a); void a.offsetWidth; }
      a.textContent = texto; a.classList.remove("fuera");
      clearTimeout(tAv); tAv = setTimeout(() => a.classList.add("fuera"), Math.min(8000, Math.max(3500, texto.length * 60)));
    };
    // #msj se queda (lo usa el resto del código) pero escondido: cada texto nuevo pasa al aviso de abajo
    const vigilarMsj = () => { const m = document.getElementById("msj"); if (!m) return;
      new MutationObserver(() => { const t = m.textContent.trim(); if (t && t !== "…") window.avisar(t); })
        .observe(m, {childList: true, characterData: true, subtree: true}); };
    if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", vigilarMsj); else vigilarMsj(); }
  const sistema = window.matchMedia("(prefers-color-scheme: dark)");
  const leer = () => { try { return localStorage.getItem("tema"); } catch (e) { return null; } };
  const oscuro = () => { const t = leer(); return t ? t === "oscuro" : sistema.matches; };

  // tema con iconos minimalistas del mismo estilo que los logos (sol = pasar a claro, luna = pasar a oscuro)
  const G = "#78858F", C = "#81D4FA";
  const SOL = `<svg viewBox="0 0 48 48" width="40" height="40" aria-hidden="true"><g stroke="${C}" stroke-width="3.2" stroke-linecap="round">`
    + [0, 45, 90, 135, 180, 225, 270, 315].map(a => { const r = a * Math.PI / 180, c = Math.cos(r), n = Math.sin(r);
        return `<line x1="${(24 + 14.5 * c).toFixed(1)}" y1="${(24 + 14.5 * n).toFixed(1)}" x2="${(24 + 19.5 * c).toFixed(1)}" y2="${(24 + 19.5 * n).toFixed(1)}"/>`; }).join("")
    + `</g><circle cx="24" cy="24" r="8.5" fill="#FFFFFF" stroke="${G}" stroke-width="3.2"/></svg>`;
  const LUNA = `<svg viewBox="3 3 42 42" width="40" height="40" aria-hidden="true">`
    + `<path d="M30.5,8.5 A16,16 0 1 0 39.5,33 A13,13 0 0 1 30.5,8.5 Z" fill="#FFFFFF" stroke="${G}" stroke-width="3.2" stroke-linejoin="round"/>`
    + `<g stroke="${C}" stroke-width="2.6" stroke-linecap="round"><line x1="37" y1="12" x2="37" y2="20"/><line x1="33" y1="16" x2="41" y2="16"/></g>`
    + `<circle cx="42" cy="25" r="1.8" fill="${C}"/></svg>`;

  // iconos pequeños con el mismo estilo (vistas del calendario, candado, lupa). Uso: ICO.cal() → <svg class="ico">
  const ico = cuerpo => `<svg class="ico" viewBox="0 0 48 48" aria-hidden="true">${cuerpo}</svg>`;
  const hoja = (y = 12) => `<rect x="9" y="${y}" width="30" height="${40 - y}" rx="5" fill="#FFFFFF" stroke="${G}" stroke-width="3.4"/>`;
  const anillas = `<path d="M17,13 V8 a2.6,2.6 0 1 1 5.2,0 V10 M27,13 V8 a2.6,2.6 0 1 1 5.2,0 V10" fill="none" stroke="${G}" stroke-width="3" stroke-linecap="round"/>`;
  const l = (x1, y, x2, c = C, w = 3) => `<line x1="${x1}" y1="${y}" x2="${x2}" y2="${y}" stroke="${c}" stroke-width="${w}" stroke-linecap="round"/>`;
  const AC = "#29B6F6";
  window.ICO = {
    // 9-nov (D): tarta para la pestaña «Cumpleaños» del formulario
    cumple: () => ico(`<rect x="10" y="25" width="28" height="15" rx="4" fill="#FFFFFF" stroke="${G}" stroke-width="3.4"/>`
      + `<path d="M11.5,31.5 q4.2,3.6 8.4,0 t8.4,0 t8.4,0" fill="none" stroke="${C}" stroke-width="2.6" stroke-linecap="round"/>`
      + `<line x1="24" y1="25" x2="24" y2="17" stroke="${G}" stroke-width="3.4" stroke-linecap="round"/>`
      + `<path d="M24,6.5 c3.2,3.6 3.2,7 0,8 c-3.2,-1 -3.2,-4.4 0,-8 Z" fill="${AC}"/>`),
    // 11-nov: despertador antiguo (dos campanas arriba, dos patitas abajo) para la casilla «Que suene alarma»
    despertador: () => ico(`<path d="M-6.5,0 a6.5,6.5 0 0 1 13,0 Z" transform="translate(11.5,14) rotate(-38)" fill="${AC}" stroke="${G}" stroke-width="3" stroke-linejoin="round"/>`
      + `<path d="M-6.5,0 a6.5,6.5 0 0 1 13,0 Z" transform="translate(36.5,14) rotate(38)" fill="${AC}" stroke="${G}" stroke-width="3" stroke-linejoin="round"/>`
      + `<line x1="15" y1="38" x2="10.5" y2="45" stroke="${G}" stroke-width="3.4" stroke-linecap="round"/><line x1="33" y1="38" x2="37.5" y2="45" stroke="${G}" stroke-width="3.4" stroke-linecap="round"/>`
      + `<circle cx="24" cy="26" r="15" fill="#FFFFFF" stroke="${G}" stroke-width="3.4"/>`
      + `<path d="M24,17 V26 L30,30" fill="none" stroke="${C}" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/><circle cx="24" cy="26" r="2" fill="${AC}"/>`),
    // 11-nov: reloj para la pestaña «Cuenta atrás» del formulario
    reloj: () => ico(`<circle cx="24" cy="26" r="15" fill="#FFFFFF" stroke="${G}" stroke-width="3.4"/>`
      + `<path d="M24,17 V26 L30,30" fill="none" stroke="${C}" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/>`
      + `<line x1="20" y1="6" x2="28" y2="6" stroke="${G}" stroke-width="3.4" stroke-linecap="round"/><circle cx="24" cy="26" r="2" fill="${AC}"/>`),
    cal: () => ico(hoja(14) + l(15, 21, 33) + `<g stroke="${C}" stroke-width="2.6" stroke-linecap="round"><line x1="19.5" y1="26" x2="19.5" y2="38"/><line x1="28.5" y1="26" x2="28.5" y2="38"/></g>`
      + l(14.5, 29, 33.5, C, 2.6) + l(14.5, 35, 33.5, C, 2.6) + `<rect x="21.5" y="30.5" width="5" height="4" rx="1" fill="${AC}"/>` + anillas),
    semana: () => ico(hoja(14) + l(15, 21, 33) + `<rect x="13.5" y="26" width="21" height="6" rx="2" fill="${AC}"/>` + l(15, 37, 33, C, 2.6) + anillas),
    mes: () => ico(hoja(14) + l(15, 21, 33) + [26.5, 31.5, 36.5].map(y => `<rect x="14" y="${y - 1.6}" width="3.2" height="3.2" rx=".8" fill="${AC}"/>` + l(21, y, 33, C, 2.6)).join("") + anillas),
    // tres puntos del menú de vistas e «Ir a hoy» (hoja con el día de hoy marcado)
    puntos: () => ico(`<circle cx="24" cy="11" r="3.8" fill="${G}"/><circle cx="24" cy="24" r="3.8" fill="${G}"/><circle cx="24" cy="37" r="3.8" fill="${G}"/>`),
    hoy: () => ico(hoja(14) + l(15, 21, 33) + `<circle cx="24" cy="31" r="5.5" fill="${AC}"/>` + anillas),
    lupa: () => ico(`<line x1="29" y1="29" x2="39" y2="39" stroke="${G}" stroke-width="5" stroke-linecap="round"/><circle cx="21" cy="21" r="11" fill="#FFFFFF" stroke="${G}" stroke-width="3.4"/>`
      + `<path d="M15.5,19 a6,6 0 0 1 5,-4.5" fill="none" stroke="${C}" stroke-width="2.8" stroke-linecap="round"/>`),
    candado: (abierto) => ico(`<path d="${abierto ? "M16,22 V15 a8,8 0 0 1 15.5,-2.5" : "M16,22 V15 a8,8 0 0 1 16,0 V22"}" fill="none" stroke="${G}" stroke-width="3.4" stroke-linecap="round"/>`
      + `<rect x="10" y="21" width="28" height="20" rx="5" fill="#FFFFFF" stroke="${G}" stroke-width="3.4"/>`
      + `<circle cx="24" cy="29.5" r="2.6" fill="${abierto ? C : AC}"/><line x1="24" y1="31" x2="24" y2="35" stroke="${abierto ? C : AC}" stroke-width="2.6" stroke-linecap="round"/>`),
    // editor de notas
    volver: () => ico(`<path d="M37,24 H12 M23,13 L12,24 L23,35" fill="none" stroke="${G}" stroke-width="4" stroke-linecap="round" stroke-linejoin="round"/>`),
    editar: () => ico(`<g transform="rotate(45 24 24)"><rect x="19" y="6" width="10" height="27" rx="2" fill="${AC}" stroke="${G}" stroke-width="3"/>`
      + `<path d="M19,33 L24,43 L29,33 Z" fill="#FFFFFF" stroke="${G}" stroke-width="3" stroke-linejoin="round"/>`
      + `<line x1="19" y1="12" x2="29" y2="12" stroke="${G}" stroke-width="3"/></g>`),
    ver: () => ico(`<path d="M5,24 Q24,6 43,24 Q24,42 5,24 Z" fill="#FFFFFF" stroke="${G}" stroke-width="3.4" stroke-linejoin="round"/>`
      + `<circle cx="24" cy="24" r="6.5" fill="${C}"/><circle cx="24" cy="24" r="2.8" fill="${AC}"/>`),
    casilla: () => ico(`<rect x="9" y="9" width="30" height="30" rx="7" fill="#FFFFFF" stroke="${G}" stroke-width="3.4"/>`
      + `<path d="M16,24.5 l5.5,5.5 l11,-12" fill="none" stroke="${AC}" stroke-width="4" stroke-linecap="round" stroke-linejoin="round"/>`),
    fijar: () => ico(`<line x1="24" y1="30" x2="24" y2="43" stroke="${G}" stroke-width="3.4" stroke-linecap="round"/>`
      + `<path d="M17,7 H31 L29,17 L35,26 H13 L19,17 Z" fill="${C}" stroke="${G}" stroke-width="3.2" stroke-linejoin="round"/>`),
    borrar: () => ico(`<path d="M12,14 L14.5,40 a3,3 0 0 0 3,2.7 H30.5 a3,3 0 0 0 3,-2.7 L36,14" fill="#FFFFFF" stroke="${G}" stroke-width="3.4" stroke-linejoin="round"/>`
      + l(8, 13, 40, G, 3.4) + `<path d="M19,13 V8 H29 V13" fill="none" stroke="${G}" stroke-width="3.2" stroke-linejoin="round"/>`
      + `<g stroke="${C}" stroke-width="2.8" stroke-linecap="round"><line x1="20" y1="20" x2="20.8" y2="35"/><line x1="28" y1="20" x2="27.2" y2="35"/></g>`),
    // 2-dic (D): sin emojis en la web → festivo (matasuegras con confeti), nota, hecho y aviso dibujados
    fiesta: () => ico(`<path d="M9,41 L17,15 L33,31 Z" fill="${AC}" stroke="${G}" stroke-width="3.2" stroke-linejoin="round"/>`
      + `<path d="M13.5,29 L22.5,38 M15.5,22 L28,34.5" stroke="#FFFFFF" stroke-width="2.4" stroke-linecap="round"/>`
      + `<path d="M26,9 q3,4 -1,7 M35,15 q5,-1 6,3 M30,22 l8,-8" fill="none" stroke="${C}" stroke-width="2.6" stroke-linecap="round"/>`
      + `<circle cx="38" cy="8" r="2.2" fill="${AC}"/><circle cx="41" cy="26" r="2.2" fill="${C}"/><circle cx="21" cy="7" r="1.8" fill="${G}"/>`),
    nota: () => ico(`<path d="M11,7 H29 L37,15 V41 H11 Z" fill="#FFFFFF" stroke="${G}" stroke-width="3.4" stroke-linejoin="round"/>`
      + `<path d="M29,7 V15 H37" fill="none" stroke="${G}" stroke-width="3" stroke-linejoin="round"/>`
      + l(17, 22, 31) + l(17, 28, 31) + l(17, 34, 26)),
    // el color de la palomita es el del texto (botón verde «Hecho» → blanca; «Hecho» en verde → verde)
    hecho: () => ico(`<path d="M11,25.5 l8.5,8.5 l18,-19" fill="none" stroke="currentColor" stroke-width="5" stroke-linecap="round" stroke-linejoin="round"/>`),
    aviso: () => ico(`<path d="M24,7 L42,39 H6 Z" fill="#FFFFFF" stroke="${G}" stroke-width="3.4" stroke-linejoin="round"/>`
      + `<line x1="24" y1="19" x2="24" y2="29" stroke="#E66100" stroke-width="4" stroke-linecap="round"/><circle cx="24" cy="34" r="2.3" fill="#E66100"/>`),
    // 7-dic (D): «Archivadas» (caja de archivo con su asa) y «Colores a la vista» (tres círculos de color)
    archivo: () => ico(`<rect x="7" y="9" width="34" height="9" rx="3" fill="${AC}" stroke="${G}" stroke-width="3.2"/>`
      + `<path d="M10,18 V37 a3,3 0 0 0 3,3 H35 a3,3 0 0 0 3,-3 V18" fill="#FFFFFF" stroke="${G}" stroke-width="3.2" stroke-linejoin="round"/>`
      + l(19, 26, 29, C, 3.6)),
    colores: () => ico(`<circle cx="17" cy="19" r="10" fill="#E01B24" stroke="${G}" stroke-width="3"/><circle cx="31" cy="19" r="10" fill="#F6D32D" stroke="${G}" stroke-width="3"/>`
      + `<circle cx="24" cy="31" r="10" fill="${AC}" stroke="${G}" stroke-width="3"/>`),
    // 6-dic (D): «Nombre» en «Ordenar por» de Notas: las letras ABC con una raya azul debajo
    abc: () => ico(`<text x="24" y="31" text-anchor="middle" font-family="Nunito, sans-serif" font-size="23" font-weight="900" letter-spacing="-1" textLength="42" lengthAdjust="spacingAndGlyphs" fill="${G}">ABC</text>`
      + l(5, 39, 43, C, 3.6)),
    // IMPORTANTE (texto en MAYÚSCULAS), en lugar de ❗
    imp: () => `<svg class="ico ico-imp" viewBox="0 0 48 48" aria-hidden="true"><circle cx="24" cy="24" r="19" fill="#E01B24"/>`
      + `<line x1="24" y1="13" x2="24" y2="27" stroke="#FFFFFF" stroke-width="5.5" stroke-linecap="round"/><circle cx="24" cy="35" r="3.3" fill="#FFFFFF"/></svg>`,
  };
  // la lupa dentro de los buscadores (fondo del campo)
  const LUPA_URL = `url("data:image/svg+xml,${encodeURIComponent(window.ICO.lupa().replace('class="ico"', 'xmlns="http://www.w3.org/2000/svg"'))}")`;

  function aplicar() {
    const o = oscuro();
    html.dataset.tema = o ? "oscuro" : "claro";
    const fondo = o ? "#2e3036" : "#f6f5f4";
    let m = document.querySelector('meta[name="theme-color"]');
    if (!m) { m = document.createElement("meta"); m.name = "theme-color"; document.head.append(m); }
    m.content = fondo;
    try { window.Recordatorios && window.Recordatorios.tema(o, fondo); } catch (e) {}
    aPintar();   // la ventana de Ajustes, si está abierta
  }
  aplicar();
  sistema.addEventListener("change", aplicar);
  window.addEventListener("storage", ev => { if (ev.key === "tema") aplicar(); });   // cambiado en la otra página
  window.temaMenu = {aplicar};

  const CSS = `
/* botones-icono de la barra de arriba, sin recuadro (como la lupa y la rueda de Nata Cartera) */
.vistas > .bico { width: 46px; min-height: 46px; padding: 0; border: 0; background: none; border-radius: 23px; flex: none; }
.vistas > .bico:active, .vistas > .bico.abierta { background: var(--sel); }
.vistas > .bico .ico, .vistas > .bico svg { width: 28px; height: 28px; vertical-align: middle; }
.vistas > .bico img { width: 27px; height: 31px; display: block; margin: 0 auto; }
html.estrecho .vistas > .bico { width: 40px; }
/* 6-dic (D): el borde del oscuro también está en claro (transparente): al cambiar de tema las cajas miden igual y nada baila */
:is(#aacercac, #aaccc, #menuv) { border: 2px solid transparent; }
:is(#editar .caja, #selmes .caja, #selsem .caja) { border: 2px solid transparent; border-bottom: 0; }
/* 10-nov (D): TEMA OSCURO: lo que va encima de otra cosa (Ajustes, formulario, selectores, avisos, guía) en grises más claros
   para que se distinga del fondo, y detrás el mismo oscurecido con desenfoque que el menú del logo */
:root[data-tema="oscuro"] :is(#acaja, #gcaja, #bcaja, #editar .caja, #selmes .caja, #selsem .caja, #dlg form, #menuv) {
  --fondo: #303038; --tarjeta: #3e3e48; --linea: #50505b; --sel: #3b4b62; }
:root[data-tema="oscuro"] :is(#editar .caja, #selmes .caja, #selsem .caja) { border: 2px solid var(--borde); border-bottom: 0;
  box-shadow: 0 -10px 40px rgba(0,0,0,.5); }
:root[data-tema="oscuro"] #menuv { border: 2px solid var(--borde); box-shadow: 0 10px 30px rgba(0,0,0,.55); }
:root[data-tema="oscuro"] :is(#afondo, #editar, #selmes, #selsem, #dlg) {
  background: radial-gradient(circle at 50% 50%, rgba(0,0,0,.35) 0%, rgba(0,0,0,.62) 55%, rgba(0,0,0,.82) 100%);
  -webkit-backdrop-filter: blur(3px); backdrop-filter: blur(3px); }
:where(:focus-visible) { outline: 2px solid var(--acento); outline-offset: -2px; }   /* el contorno del navegador sale negro o blanco */
::placeholder { color: var(--suave); opacity: .85; }   /* el gris del navegador no se leía en oscuro */
.ico { width: 1.3em; height: 1.3em; flex: none; vertical-align: -.3em; }
.ico.ico-imp { width: 1.05em; height: 1.05em; vertical-align: -.15em; margin-right: 3px; }
button:has(> .ico) { display: inline-flex; align-items: center; justify-content: center; gap: 6px; }
input#bq, input#buscar { background-image: ${LUPA_URL}; background-repeat: no-repeat; background-position: 11px center;
  background-size: 22px 22px; padding-left: 42px; }
/* confirmar borrar: mismo fondo degradado y misma tarjeta que el menú */
#bfondo { position: fixed; inset: 0; z-index: 60; display: flex; align-items: center; justify-content: center;
  padding: 16px; opacity: 0; transition: opacity .18s ease;
  background: radial-gradient(circle at 50% 50%, rgba(0,0,0,.35) 0%, rgba(0,0,0,.62) 55%, rgba(0,0,0,.82) 100%);
  -webkit-backdrop-filter: blur(3px); backdrop-filter: blur(3px); }
#bfondo[hidden] { display: none; }
#bfondo.si { opacity: 1; }
#bcaja { background: var(--tarjeta); color: var(--texto); border: 2px solid var(--borde); border-radius: 22px;
  padding: 20px 16px 16px; width: min(100%, 340px); box-shadow: 0 18px 50px rgba(0,0,0,.45); text-align: center;
  transform: scale(.92); transition: transform .18s ease; }
#bfondo.si #bcaja { transform: scale(1); }
#bcaja .ico { width: 48px; height: 48px; display: block; margin: 0 auto 8px; vertical-align: 0; }
#bcaja h2 { margin: 0 0 8px; padding-bottom: 4px; font-size: 1.15rem; font-weight: 800; border-bottom: 1px solid var(--borde); }   /* 9-nov (D): línea fina debajo; centrado porque la ventana va centrada */
#bcaja p { margin: 0 0 4px; color: var(--suave); overflow-wrap: anywhere; }
#bcaja p.bque { color: var(--texto); font-weight: 600; }
#bcaja .bbotones { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; margin-top: 16px; }
#bcaja .bbotones button { min-height: 48px; border-radius: 14px; font: inherit; font-weight: 600; cursor: pointer;
  background: var(--fondo); color: var(--texto); border: 2px solid transparent; }
#bcaja .bbotones #bsi { background: #c01c28; color: #ffffff; border-color: #a51d2d; }
#bcaja .bbotones.serie { grid-template-columns: 1fr; }
#bcaja .bbotones.serie #bno { order: 3; }
#bcaja .bbotones #bsi2 { background: #c01c28; color: #ffffff; border-color: #a51d2d; }
#bcaja .bbotones #bsi2[hidden] { display: none; }
#bcaja .bbotones button:active { transform: scale(.96); }
#bcaja.neutro .ico { display: none; }
#bcaja.neutro .bbotones #bsi { background: var(--acento); border-color: var(--acento); color: var(--hoy-texto, #ffffff); }
#bcaja.neutro .bbotones #bsi2 { background: var(--tarjeta); color: var(--texto); border-color: var(--borde); }
@media (prefers-reduced-motion: reduce) { #bfondo, #bcaja { transition: none; } }`;


  const hayCal = true;
  const pagina = location.pathname.startsWith("/notas") ? "notas" : "cal";

  const R = pagina === "notas" ? "/notas" : "/cal";   // los iconos (logo.svg, logo-notas.svg) se sirven en las dos rutas
  /* AJUSTES (10-nov-2026): ventana que sube desde abajo al pulsar «Ajustes» en el menú.
     Tema · tamaño de la letra · aviso de las citas nuevas · número de la semana · ver las tareas hechas
     · casillas marcadas al final (notas) · volver a ver la guía · acerca de (versión, licencia, código).
     Todo se guarda en este móvil (tema en «tema», lo demás en «ajustes») y se aplica al momento. */
  const AV = [[null, tr("av_ninguno")], [0, tr("av_0")], [30, tr("av_30")], [60, tr("av_60")], [120, tr("av_120")],
    [180, tr("av_180")], [360, tr("av_360")], ["dia", tr("av_dia")], [1440, tr("av_1440")],
    [2880, tr("av_2880")], [10080, tr("av_10080")]];
  const HORAS = (a, b) => { const l = []; for (let h = a; h <= b; h++) for (const m of ["00", "30"]) l.push(String(h).padStart(2, "0") + ":" + m); return l; };
  const LETRAS = [[0.9, tr("l_peq"), ".95rem"], [1, tr("l_normal"), "1.15rem"], [1.15, tr("l_grande"), "1.35rem"], [1.3, tr("l_muygrande"), "1.6rem"]];
  // rueda dentada con el estilo de los logos (contorno gris, centro azul claro)
  const RUEDA = (() => {
    let d = "";
    for (let k = 0; k < 8; k++) for (const [g, r] of [[-14, 15], [-8, 19.5], [8, 19.5], [14, 15]]) {
      const t = (k * 45 + g) * Math.PI / 180;
      d += (d ? " L" : "M") + (24 + r * Math.cos(t)).toFixed(1) + "," + (24 + r * Math.sin(t)).toFixed(1);
    }
    return `<svg viewBox="0 0 48 48" width="40" height="40" aria-hidden="true"><path d="${d} Z" fill="#FFFFFF" stroke="${G}" stroke-width="3.2" stroke-linejoin="round"/>`
      + `<circle cx="24" cy="24" r="6" fill="none" stroke="${C}" stroke-width="3.2"/></svg>`;
  })();
  const CSS_AJ = `
#afondo { position: fixed; inset: 0; z-index: 55; display: flex; align-items: center; justify-content: center;
  padding: calc(16px + env(safe-area-inset-top)) 12px calc(16px + env(safe-area-inset-bottom)); box-sizing: border-box;
  background: rgba(0,0,0,.45); opacity: 0; transition: opacity .18s ease; }
#afondo[hidden] { display: none; }
#afondo.si { opacity: 1; }
#acaja { background: var(--fondo); color: var(--texto); width: 100%; max-width: 560px; max-height: 100%; box-sizing: border-box;
  display: flex; flex-direction: column; overflow: hidden; border-radius: 16px; box-shadow: 0 10px 40px rgba(0,0,0,.35);
  transform: scale(.96); transition: transform .18s ease; }
#afondo.si #acaja { transform: none; }
#acaja [hidden] { display: none !important; }
#acaja h2 { flex: none; margin: 0; padding: 16px 20px 10px; font-size: 1.3rem; font-weight: 800; border-bottom: 1px solid var(--linea); }
#acuerpo { flex: 1; min-height: 0; overflow-y: auto; overscroll-behavior: contain; padding: 0 16px 16px; }
#acaja h3 { margin: 16px 8px 6px; font-size: .78rem; font-weight: 800; color: var(--suave); text-transform: uppercase; letter-spacing: .06em; }
:is(#acaja, #aaccc) .agrupo { background: var(--tarjeta); border-radius: 14px; padding: 0 14px; }
:is(#acaja, #aaccc) .acampo + .acampo { border-top: 1px solid var(--linea); }
:is(#acaja, #aaccc) .acampo { display: flex; align-items: center; justify-content: space-between; gap: 12px; min-height: 56px;
  color: var(--texto); font-size: 1rem; cursor: pointer; }
:is(#acaja, #aaccc) .acampo > span { font-weight: 800; min-width: 0; padding: 6px 0; overflow-wrap: anywhere; }   /* si no cabe, en dos líneas (se salía de la tarjeta) */
:is(#acaja, #aaccc) .acampo.col { flex-direction: column; align-items: stretch; gap: 8px; padding: 12px 0; cursor: default; }
:is(#acaja, #aaccc) .anota { margin: -2px 2px 0; font-size: .8rem; color: var(--suave); }
:is(#acaja, #aaccc) .agrupo > .anota { margin: 0 2px; padding: 8px 0 12px; }   /* nota suelta al final de un grupo: relleno (el margen se escapaba fuera de la tarjeta) */
:is(#acaja, #aaccc) .aseg { display: grid; grid-auto-flow: column; grid-auto-columns: 1fr; gap: 4px; padding: 4px; border-radius: 12px; background: var(--fondo); }
:is(#acaja, #aaccc) .aseg button { display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 3px;
  min-height: 46px; padding: 6px 2px; border: 0; border-radius: 9px; background: none; color: var(--suave);
  font: inherit; font-size: .88rem; font-weight: 600; line-height: 1.15; cursor: pointer; }
:is(#acaja, #aaccc) .aseg button.este { background: var(--tarjeta); color: var(--acento-letra, var(--acento)); font-weight: 800; box-shadow: 0 1px 4px rgba(0,0,0,.2); }
:is(#acaja, #aaccc) .aseg b { line-height: 1; font-weight: 800; }
:is(#acaja, #aaccc) .aseg small { font-size: .72rem; }
:is(#acaja, #aaccc) .aseg i { display: flex; gap: 2px; height: 26px; align-items: center; }
:is(#acaja, #aaccc) .aseg i svg { width: 26px; height: 26px; }
:is(#acaja, #aaccc) .aseg i.dos svg { width: 21px; height: 21px; }
#acaja select { -webkit-appearance: none; appearance: none; flex: none; min-width: 0; max-width: 62%; min-height: 50px; field-sizing: content;
  padding: 0 18px 0 0; border: 0; background: none; color: var(--suave); font: inherit; text-align: right; text-align-last: right;
  background: url("data:image/svg+xml,<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 10 16'><path d='M2,2 l6,6 l-6,6' fill='none' stroke='%2367626f' stroke-width='2' stroke-linecap='round' stroke-linejoin='round'/></svg>") no-repeat right center / 9px 15px; }
#acaja select:focus { outline: none; color: var(--acento-letra, var(--acento)); font-weight: 700; }
#acaja input.aint { -webkit-appearance: none; appearance: none; position: relative; flex: none; width: 50px; height: 30px; margin: 0;
  min-width: 0; min-height: 0; padding: 0; border: 0; box-sizing: border-box;   /* sin los estilos generales de input de las páginas */
  border-radius: 15px; background: color-mix(in srgb, var(--suave) 45%, transparent); cursor: pointer; transition: background .15s; }
#acaja input.aint::before { content: ""; position: absolute; top: 3px; left: 3px; width: 24px; height: 24px; border-radius: 50%;
  background: #ffffff; box-shadow: 0 1px 3px rgba(0,0,0,.3); transition: transform .15s; }
#acaja input.aint:checked { background: var(--acento); }
#acaja input.aint:checked::before { transform: translateX(20px); }
/* 29-nov (D): «Ajustes avanzados» plegado (país de los festivos) */
#acaja details.aavanz > summary { list-style: none; cursor: pointer; margin: 16px 8px 6px; font-size: .78rem; font-weight: 800;
  color: var(--suave); text-transform: uppercase; letter-spacing: .06em; }
#acaja details.aavanz > summary::-webkit-details-marker { display: none; }
#acaja details.aavanz > summary::after { content: " ▸"; }
#acaja details.aavanz[open] > summary::after { content: " ▾"; }
#acaja button.acampo { width: 100%; padding: 0; border: 0; background: none; font: inherit; text-align: left; }
#acaja .acampo em { font-style: normal; color: var(--suave); font-size: .9rem; padding-right: 18px;
  background: url("data:image/svg+xml,<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 10 16'><path d='M2,2 l6,6 l-6,6' fill='none' stroke='%2367626f' stroke-width='2' stroke-linecap='round' stroke-linejoin='round'/></svg>") no-repeat right center / 9px 15px; }
/* 30-nov (repaso): las filas-botón con texto largo parten en dos líneas en vez de echar la flecha fuera de la tarjeta;
   un desplegable con texto largo se corta con «…» */
#acaja .aboton > span { white-space: normal; }
#acaja select { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }   /* pantalla estrecha: el nombre en dos líneas, el valor entero */
#acaja .acampo em { white-space: nowrap; flex: none; }
/* 10-nov: fila-casilla dentro de un campo con nota, filas-botón (guía, código) y la cabecera de «Acerca de» */
#acaja .acampo.afila { min-height: 0; }
#acaja .aboton { width: 100%; border: 0; padding: 0; background: none; font: inherit; text-align: left; text-decoration: none; border-radius: 0; }
#acaja .acampo em { font-style: normal; color: var(--suave); }
#acaja .aboton em { color: var(--acento-letra, var(--acento)); font-weight: 700; padding-right: 18px;
  background: url("data:image/svg+xml,<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 10 16'><path d='M2,2 l6,6 l-6,6' fill='none' stroke='%2367626f' stroke-width='2' stroke-linecap='round' stroke-linejoin='round'/></svg>") no-repeat right center / 9px 15px; min-height: 15px; }
/* 30-nov (D): «Acerca de» aparte: fila al final de Ajustes y ventana propia encima, todo centrado */
#acaja .afila-acerca { margin-top: 18px; }
#acaja .afila-acerca .anom { display: flex; align-items: center; gap: 10px; }
#acaja .afila-acerca .aico { width: 20px; height: 20px; flex: none; color: var(--acento); }
:is(#aacercaf, #aaccf) { position: absolute; inset: 0; z-index: 2; display: flex; align-items: center; justify-content: center; padding: 20px;
  background: rgba(0,0,0,.35); }
#aaccf[hidden], #aacercaf[hidden], #aacercaf [hidden] { display: none !important; }
#aacercac { background: var(--tarjeta); color: var(--texto); width: 100%; max-width: 380px; max-height: 100%; overflow-y: auto; box-sizing: border-box;
  border-radius: 16px; display: flex; flex-direction: column; align-items: center; text-align: center; padding: 26px 20px 18px;
  box-shadow: 0 10px 40px rgba(0,0,0,.35); }
#aacercac .aalogo { width: 72px; height: 82px; margin-bottom: 10px; flex: none; }
#aacercac .aanom { font-size: 1.3rem; font-weight: 800; }
#aacercac .aaver { color: var(--suave); font-size: .9rem; margin: 2px 0 14px; }
#aacercac .aatxt { margin: 0 0 8px; font-size: .85rem; color: var(--suave); }
#aacercac .aapildora { margin: 8px 0 4px; min-height: 44px; display: inline-flex; align-items: center; padding: 0 20px; border: 0; border-radius: 22px;
  background: var(--fondo); color: var(--acento-letra, var(--acento)); font: inherit; font-weight: 700; text-decoration: none; }
#aacercac .aafirma { min-height: 36px; display: inline-flex; align-items: center; color: var(--suave); font-size: .75rem; text-decoration: none; margin: 4px 0 12px; }
#aacercac #aacercacerrar { width: 100%; min-height: 48px; border: 0; border-radius: 24px; background: var(--acento); color: var(--hoy-texto); font: inherit; font-weight: 700; }
/* 13-dic (D): Ajustes → Accesibilidad, en su ventana, como «Acerca de» */
#aaccc { background: var(--fondo); color: var(--texto); width: 100%; max-width: 420px; max-height: 100%; overflow-y: auto; box-sizing: border-box; border-radius: 16px;
  padding: 18px 16px 16px; box-shadow: 0 10px 40px rgba(0,0,0,.35); }
#aaccc h2 { margin: 0 4px 12px; font-size: 1.3rem; font-weight: 800; }
#aaccc #aacccerrar { width: 100%; min-height: 48px; margin-top: 16px; border: 0; border-radius: 24px; background: var(--acento); color: var(--hoy-texto); font: inherit; font-weight: 700; }
:root[data-tema="oscuro"] :is(#aacercac, #aaccc) { border: 2px solid var(--borde); }
#acaja div.acampo em { background: none; padding-right: 0; }
#acaja .apie { margin: 14px 8px 0; text-align: center; font-size: .78rem; color: var(--suave); }
/* 29-nov (D): papelera */
#acaja .apapnota { padding: 12px 0 4px; }
#acaja .apapvacia { padding: 4px 0 12px; }
#acaja .apap { cursor: default; gap: 8px; padding: 6px 0; }
#acaja .apaptxt { flex: 1; min-width: 0; display: flex; flex-direction: column; }
html.estrecho #acaja .apap { flex-wrap: wrap; justify-content: flex-end; }   /* letra grande: el texto con todo el ancho y los botones debajo */
html.estrecho #acaja .apaptxt { flex: 1 1 100%; }
#acaja .apaptxt b { font-weight: 700; overflow-wrap: anywhere; }
#acaja .apaptxt small { color: var(--suave); font-size: .8rem; }
#acaja .apaprec { flex: none; min-height: 40px; padding: 0 12px; border: 2px solid var(--acento); border-radius: 10px;
  background: none; color: var(--acento-letra, var(--acento)); font: inherit; font-size: .9rem; font-weight: 800; cursor: pointer; }
#acaja .apapdel { flex: none; width: 40px; height: 40px; padding: 8px; border: 0; background: none; color: var(--rojo); cursor: pointer; }
#acaja .apapdel svg { width: 100%; height: 100%; }
#acaja #apaplista + .acampo { border-top: 1px solid var(--linea); }
/* 30-nov (D): ventana centrada: título fijo arriba, secciones con icono, botón Aceptar abajo a la derecha */
#acaja h3, #acaja details.aavanz > summary { display: flex; align-items: center; gap: 8px; }
#acaja .aico { width: 20px; height: 20px; flex: none; color: var(--acento); }
#acaja .apiebtn { flex: none; display: flex; justify-content: flex-end; padding: 10px 16px 14px; border-top: 1px solid var(--linea); }
#acaja .apiebtn button { min-height: 44px; padding: 0 26px; border: 0; border-radius: 22px; background: var(--acento); color: var(--hoy-texto);
  font: inherit; font-weight: 700; cursor: pointer; }
/* 6-dic (D): Ajustes sin borde en oscuro, como las demás Nata */
:root[data-tema="oscuro"] #acaja { box-shadow: 0 10px 40px rgba(0,0,0,.5); }
@media (prefers-reduced-motion: reduce) { #afondo, #acaja, #acaja input.aint, #acaja input.aint::before { transition: none; } }`;

  function aCaja() {
    let f = document.getElementById("afondo");
    if (f) return f;
    const st = document.createElement("style"); st.textContent = CSS_AJ; document.head.append(st);
    f = document.createElement("div"); f.id = "afondo"; f.hidden = true;
    const ACC = window.Accesible ? Accesible.texto("titulo") : "Accesibilidad";
    let carpDef = "Documents/Recordatorios";   // ruta de la carpeta por defecto, según la app
    try { if (window.Recordatorios && window.Recordatorios.copiaAutoCarpetaDef) carpDef = window.Recordatorios.copiaAutoCarpetaDef(); } catch (e) {}
    f.innerHTML = `<div id="acaja" role="dialog" aria-modal="true" aria-labelledby="atit">
      <h2 id="atit">${tr("m_ajustes")}</h2>
      <h3>${tr("a_aspecto")}</h3>
      <div class="agrupo">
        <div class="acampo col"><span>${tr("a_tema")}</span>
          <div class="aseg" id="atema"><button type="button" data-v=""><i class="dos">${SOL}${LUNA}</i>${tr("a_auto")}</button><button type="button" data-v="claro"><i>${SOL}</i>${tr("a_claro")}</button><button type="button" data-v="oscuro"><i>${LUNA}</i>${tr("a_oscuro")}</button></div>
          <p class="anota">${tr("a_tema_nota")}</p></div>
      </div>
      <h3 class="acal">${tr("a_calendario")}</h3>
      <div class="agrupo acal">
        <label class="acampo"><span>${tr("a_aviso_nuevas")}</span><select id="aaviso">${AV.map(([v, n]) => `<option value='${JSON.stringify(v)}'>${n}</option>`).join("")}</select></label>
        <label class="acampo"><span>${tr("a_numsemana")}</span><input type="checkbox" class="aint" id="anumsemana"></label>
        <label class="acampo"><span>${tr("a_lunasol")}</span><input type="checkbox" class="aint" id="alunasol"></label>
        <label class="acampo"><span>${tr("a_verhechos")}</span><input type="checkbox" class="aint" id="averhechos"></label>
        <label class="acampo"><span>${tr("a_festivos")}</span><input type="checkbox" class="aint" id="afest"></label>
        <label class="acampo" id="afestregl"><span>${tr("a_fest_region")}</span><select id="afestreg"></select></label>
        <div class="acampo col" id="asonidosg"><label class="acampo afila"><span>${tr("a_sonidos")}</span><input type="checkbox" class="aint" id="asonidos"></label>
          <p class="anota">${tr("a_sonidos_nota")}</p></div>
        <label class="acampo aapp"><span>${tr("a_horadia")}</span><select id="ahoradia">${HORAS(5, 12).map(h => `<option>${h}</option>`).join("")}</select></label>
        <label class="acampo aapp"><span>${tr("a_resumen")}</span><select id="aresumen"><option value="no">${tr("a_no")}</option>${HORAS(6, 11).map(h => `<option>${h}</option>`).join("")}</select></label>
      </div>
      <h3>${tr("a_notas")}</h3>
      <div class="agrupo">
        <div class="acampo col"><label class="acampo afila"><span>${tr("a_alfinal")}</span><input type="checkbox" class="aint" id="aalfinal"></label>
          <p class="anota">${tr("a_alfinal_nota")}</p></div>
        <button type="button" class="acampo aboton" id="acandcambiar"><span>${tr("a_cand_cambiar")}</span><em></em></button>
        <button type="button" class="acampo aboton" id="acandolvido"><span>${tr("a_cand_olvido")}</span><em></em></button>
        <p class="anota">${tr("a_cand_nota")}</p>
      </div>
      <p class="apie">${tr("a_pie")}</p>
      <h3 class="aapp" id="acopiah">${tr("a_copia")}</h3>
      <div class="agrupo aapp" id="acopiag">
        <button type="button" class="acampo aboton" id="aexp" hidden><span>${tr("m_exportar")}</span><em></em></button>
        <button type="button" class="acampo aboton" id="aimp" hidden><span>${tr("m_importar")}</span><em></em></button>
        <div class="acampo col"><label class="acampo afila"><span>${tr("a_copia_auto")}</span><input type="checkbox" class="aint" id="acopia"></label>
          <p class="anota">${tr("a_copia_auto_nota", carpDef)}</p></div>
        <button type="button" class="acampo aboton" id="acopiaahora"><span>${tr("a_copia_ahora")}</span><em id="acopiault"></em></button>
        <div class="acampo col"><button type="button" class="acampo aboton" id="acopiacarp"><span>${tr("a_carpeta")}</span><em id="acopiacarpn"></em></button>
          <p class="anota">${tr("a_carpeta_nota", carpDef)}</p>
          <button type="button" class="acampo aboton" id="acopiadef"><span>${tr("a_carpeta_def")}</span><em></em></button></div>
      </div>
      <h3 class="aapp" id="aicsh">${tr("a_ics")}</h3>
      <div class="agrupo aapp" id="aicsg">
        <div class="acampo col"><button type="button" class="acampo aboton" id="aicsexp"><span>${tr("a_ics_exp")}</span><em></em></button>
          <p class="anota">${tr("a_ics_nota")}</p></div>
        <div class="acampo col" id="acumplesc"><button type="button" class="acampo aboton" id="acumples"><span>${tr("a_cc")}</span><em></em></button>
          <p class="anota">${tr("a_cc_nota")}</p></div>
      </div>
      <h3 class="acal" id="apaph">${tr("a_papelera")}</h3>
      <div class="agrupo acal" id="apapg">
        <p class="anota apapnota">${tr("a_pap_nota")}</p>
        <div id="apaplista"></div>
        <button type="button" class="acampo aboton" id="apapvaciar"><span>${tr("pap_vaciar")}</span><em></em></button>
      </div>
      <details class="aavanz acal"><summary>${tr("a_avanzados")}</summary>
        <div class="agrupo">
          <label class="acampo"><span>${tr("a_fest_pais")}</span><select id="afestpais"></select></label>
          <p class="anota">${tr("a_fest_nota")}</p>
        </div></details>
      <h3>${tr("a_ayuda")}</h3>
      <div class="agrupo">
        <button type="button" class="acampo aboton" id="aguia"><span>${tr("a_guia")}</span><em></em></button>
      </div>
      <div class="agrupo afila-acerca">
        <button type="button" class="acampo aboton" id="aaccb"><span class="anom">${ACC}</span><em></em></button>
        <button type="button" class="acampo aboton" id="aacercab"><span class="anom">${tr("a_acerca")}</span><em></em></button>
      </div></div>
      <div id="aaccf" hidden><div id="aaccc" role="dialog" aria-modal="true" aria-labelledby="aacct">
        <h2 id="aacct">${ACC}</h2>
        <div class="agrupo">
        <div class="acampo col"><span>${tr("a_letra")}</span>
          <div class="aseg" id="aletra">${LETRAS.map(([v, n, t]) => `<button type="button" data-v="${v}"><b style="font-size:${t}" aria-hidden="true">A</b><small>${n}</small></button>`).join("")}</div>
          <p class="anota">${tr("a_letra_nota")}</p></div>
        </div>
        <button type="button" id="aacccerrar">${tr("cerrar")}</button>
      </div></div>
      <div id="aacercaf" hidden><div id="aacercac" role="dialog" aria-modal="true">
        <img class="aalogo" src="${R}/logo.svg" alt="">
        <b class="aanom">Recordatorios</b>
        <small class="aaver" id="aacver">${tr("a_ver_web")}</small>
        <p class="aatxt">${tr("a_acerca_txt")}</p>
        <p class="aatxt">GPL-3.0 · Nunito (OFL) · date-holidays (CC BY-SA 4.0)</p>
        <button type="button" class="aapildora aapp" id="aversiones">${tr("a_buscar_act")}</button>
        <p class="aatxt aapp" id="aver"></p>
        <a class="aapildora" href="https://github.com/De098/nata-recordatorios">${tr("a_codigo")} · GitHub</a>
        <a class="aafirma" href="https://github.com/De098">${tr("firma")}&nbsp;<b>De098</b></a>
        <button type="button" id="aacercacerrar">${tr("cerrar")}</button>
      </div></div>`;
    // 30-nov (D): título fijo, cuerpo con scroll y botón Aceptar abajo a la derecha
    { const caja = f.firstElementChild, h2 = caja.querySelector("#atit"), cuerpo = document.createElement("div"); cuerpo.id = "acuerpo";
      while (h2.nextSibling) cuerpo.append(h2.nextSibling);
      const pie = document.createElement("div"); pie.className = "apiebtn";
      const ok = document.createElement("button"); ok.type = "button"; ok.id = "aacepto"; ok.textContent = tr("n_aceptar"); pie.append(ok);
      caja.append(cuerpo, pie);
      const T = c => `<svg class="aico" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${c}</svg>`;
      const IC = {
        aspecto: T('<path d="M12 3a9 9 0 100 18c1.5 0 2-1 1.5-2s0-2 1.5-2h2a3 3 0 003-3A9 9 0 0012 3z"/><circle cx="7.5" cy="11" r="1"/><circle cx="12" cy="7.5" r="1"/><circle cx="16.5" cy="11" r="1"/>'),
        cal: T('<rect x="4" y="5" width="16" height="15" rx="2"/><path d="M4 10h16M8 3v4M16 3v4"/>'),
        notas: T('<path d="M6 3h9l4 4v14H6z"/><path d="M9 12h7M9 16h7"/>'),
        copia: T('<path d="M12 4v11M7 11l5 5 5-5M5 20h14"/>'),
        ics: T('<path d="M12 16V4M7 9l5-5 5 5M5 20h14"/>'),
        papelera: T('<path d="M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13"/>'),
        voz: T('<rect x="9" y="3" width="6" height="11" rx="3"/><path d="M5 11a7 7 0 0014 0M12 18v3"/>'),
        ayuda: T('<circle cx="12" cy="12" r="9"/><path d="M9.5 9.5a2.5 2.5 0 115 0c0 1.5-2.5 2-2.5 3.5M12 17h.01"/>'),
        acerca: T('<circle cx="12" cy="12" r="9"/><path d="M12 11v6M12 7.5h.01"/>'),
        accesible: T('<circle cx="12" cy="12" r="9"/><path d="M12 7.2h.01M8 10.2l4 .8 4-.8M12 11v3M10 17.5l2-3.5 2 3.5"/>'),
        avanz: T('<path d="M4 7h10M18 7h2M4 17h2M10 17h10M16 5v4M8 15v4"/>')};
      const cual = (t, sig) => {
        const q = s => !!(sig && (sig.matches(s) || sig.querySelector(s)));
        if (t.classList.contains("avoz") || q("#avoztxt, .avozres")) return IC.voz;
        if (q("#atema")) return IC.aspecto; if (q("#aaviso")) return IC.cal; if (q("#aalfinal")) return IC.notas;
        if (q("#acopiag, #acopia")) return IC.copia; if (q("#aicsexp")) return IC.ics; if (q("#apaplista")) return IC.papelera;
        if (q("#aguia")) return IC.ayuda; if (q(".acab")) return IC.acerca; return IC.ayuda; };
      for (const h of cuerpo.querySelectorAll("h3")) h.insertAdjacentHTML("afterbegin", cual(h, h.nextElementSibling));
      // 30-nov (D): «Acerca de» va aparte, en su propia ventana encima de Ajustes; atrás o Escape cierran solo esa
      // 13-dic (D): «Accesibilidad» (tamaño de la letra) va igual, en otra ventana
      for (const [boton, capa, cierra, ico] of [["#aacercab", "#aacercaf", "#aacercacerrar", IC.acerca], ["#aaccb", "#aaccf", "#aacccerrar", IC.accesible]]) {
        const af = f.querySelector(capa);
        f.querySelector(boton + " .anom").insertAdjacentHTML("afterbegin", ico);
        f.querySelector(boton).onclick = () => {
          af.hidden = false; history.pushState(Object.assign({}, history.state, {acerca: 1}), "");
        };
        f.querySelector(cierra).onclick = () => aaCerrar();
        af.addEventListener("click", ev => { if (ev.target === af) aaCerrar(); });
      }
      for (const s of cuerpo.querySelectorAll("details.aavanz > summary")) s.insertAdjacentHTML("afterbegin", IC.avanz);
      for (const c of cuerpo.querySelectorAll("input[type=checkbox]")) c.setAttribute("role", "switch");
      ok.onclick = () => aCerrar();
      let dentro = false;   // tocar fuera de la tarjeta cierra (si el gesto empezó fuera)
      f.addEventListener("pointerdown", ev => { dentro = ev.target !== f; });
      f.addEventListener("click", ev => { if (ev.target === f && !dentro) aCerrar(); }); }
    document.body.append(f);
    for (const e of f.querySelectorAll(".acal")) e.hidden = !hayCal;
    // buscar actualizaciones: solo abre la página de versiones; se compara a ojo con la versión que se ve aquí
    const app = window.Recordatorios, hayVer = !!(app && app.abrirVersiones);
    for (const e of f.querySelectorAll(".aapp")) e.hidden = !hayVer;
    if (hayVer) {
      try { const v = app.version && app.version(); if (v) f.querySelector("#aacver").textContent = tr("a_ver", v); } catch (e) {}
      f.querySelector("#aver").textContent = tr("a_act_nota");
      f.querySelector("#aversiones").onclick = () => app.abrirVersiones();
    }
    // horas de los avisos (solo en la app: las usa el móvil para programar las alarmas)
    if (app && app.ajusteNat) {
      f.querySelector("#ahoradia").onchange = ev => app.ajusteNatPoner("horaDia", ev.target.value);
      f.querySelector("#aresumen").onchange = ev => {
        if (ev.target.value === "no") app.ajusteNatPoner("resumen", "no");
        else { app.ajusteNatPoner("resumen", "si"); app.ajusteNatPoner("horaResumen", ev.target.value); }
      };
    }
    // copia de seguridad automática (solo en la app: el puente tiene copiaAutoActiva)
    const hayCopia = !!(app && app.copiaAutoActiva);
    f.querySelector("#acopiah").hidden = f.querySelector("#acopiag").hidden = !hayCopia;
    // 29-nov: exportar a .ics (solo en la app); importar uno va por «Importar» del menú
    f.querySelector("#aicsh").hidden = f.querySelector("#aicsg").hidden = !(app && app.exportarIcs);
    f.querySelector("#aicsexp").onclick = () => { try { app.exportarIcs(); } catch (e) {} };
    // 29-nov: traer los cumpleaños de los contactos (solo en la app; pide el permiso al pulsar)
    f.querySelector("#acumplesc").hidden = !(app && app.cumplesContactos);
    f.querySelector("#acumples").onclick = () => { try { app.cumplesContactos(); } catch (e) {} };
    // 29-nov (D): papelera (solo en la app)
    f.querySelector("#apaph").hidden = f.querySelector("#apapg").hidden = !hayCal || !(app && app.pedir);
    f.querySelector("#apapvaciar").onclick = async () => {
      if (!(await window.confirmarBorrar("", tr("pap_vaciar_que")))) return;
      try { await fetch("/cal/vaciar", {method: "POST", body: ""}); } catch (e) {}
      pintarPapelera();
    };
    if (hayCopia) {
      const pintaUlt = () => { try { const u = app.copiaAutoUltima(); f.querySelector("#acopiault").textContent = u ? tr("ultima", u) : tr("ninguna"); } catch (e) {} };
      try { f.querySelector("#acopia").checked = !!app.copiaAutoActiva(); } catch (e) {}
      const pintaCarp = () => { try { const n = app.copiaAutoCarpeta ? app.copiaAutoCarpeta() : ""; f.querySelector("#acopiacarpn").textContent = n || tr("carpeta_def", carpDef); f.querySelector("#acopiadef").hidden = !n; } catch (e) {} };
      pintaUlt(); pintaCarp();
      f.querySelector("#acopiacarp").hidden = !app.copiaAutoElegir;
      f.querySelector("#acopiacarp").onclick = () => { try { app.copiaAutoElegir(); } catch (e) {} };
      window.addEventListener("copiacarpeta", () => { pintaUlt(); pintaCarp(); });
      f.querySelector("#acopiadef").onclick = () => {
        const em = f.querySelector("#acopiault"); em.textContent = tr("guardando");
        setTimeout(() => { try { app.copiaAutoDefecto(); } catch (e) {} window.dispatchEvent(new Event("copiacarpeta")); }, 30);
      };
      f.querySelector("#acopia").onchange = ev => { try { app.copiaAutoPoner(ev.target.checked); } catch (e) {} };
      if (app.exportar && app.importar) {   // antes en el menú del logo
        f.querySelector("#aexp").hidden = f.querySelector("#aimp").hidden = false;
        f.querySelector("#aexp").onclick = () => app.exportar();
        f.querySelector("#aimp").onclick = () => app.importar();
      }
      f.querySelector("#acopiaahora").onclick = () => {
        const em = f.querySelector("#acopiault");
        em.textContent = tr("guardando");
        setTimeout(() => { let m = ""; try { m = app.copiaAutoAhora(); } catch (e) { m = tr("err_generico"); } em.textContent = tr("copia_ok").test(m) ? tr("guardada_ok") : m; setTimeout(pintaUlt, 2500); }, 30);
      };
    }
    for (const b of f.querySelectorAll("#atema button")) b.onclick = () => {
      try { if (b.dataset.v) localStorage.setItem("tema", b.dataset.v); else localStorage.removeItem("tema"); } catch (e) {}
      aplicar();
    };
    for (const b of f.querySelectorAll("#aletra button")) b.onclick = () => { window.ajustes.poner("letra", Number(b.dataset.v)); aPintar(); };
    f.querySelector("#aaviso").onchange = ev => window.ajustes.poner("aviso", JSON.parse(ev.target.value));
    f.querySelector("#anumsemana").onchange = ev => window.ajustes.poner("numsemana", ev.target.checked);
    f.querySelector("#alunasol").onchange = ev => window.ajustes.poner("lunasol", ev.target.checked);   // 1-dic (D)
    f.querySelector("#averhechos").onchange = ev => window.ajustes.poner("verhechos", ev.target.checked);
    // 29-nov (D): festivos. Cambiar de país vuelve a la región automática de ese país
    f.querySelector("#afest").onchange = ev => { window.ajustes.poner("festivos", ev.target.checked); aPintar(); };
    f.querySelector("#afestreg").onchange = ev => window.ajustes.poner("festRegion", ev.target.value);
    f.querySelector("#afestpais").onchange = ev => { window.ajustes.poner("festRegion", ""); window.ajustes.poner("festPais", ev.target.value); aPintar(); };
    window.addEventListener("festivos", aPintar);   // la lista de países llega un poco después
    f.querySelector("#aalfinal").onchange = ev => window.ajustes.poner("alfinal", ev.target.checked);
    // 1-dic (D): sonido propio por aviso; solo en la app (los sonidos son del móvil)
    { let hay = false; try { hay = !!(window.Recordatorios && window.Recordatorios.sonidos); } catch (e) {}
      f.querySelector("#asonidosg").hidden = !hay;
      f.querySelector("#asonidos").onchange = ev => window.ajustes.poner("sonidos", ev.target.checked); }
    // 11-nov (D): contraseña de los candados (la hace la página de Notas). Desde el calendario se pasa a Notas con un
    // aviso en localStorage (en la app son dos vistas ya cargadas: Notas lo recoge con el evento «storage», como la guía)
    for (const [id, q] of [["#acandcambiar", "cambiar"], ["#acandolvido", "olvidar"]]) f.querySelector(id).onclick = () => {
      if (window.candadoNotas) { aCerrar(); setTimeout(() => window.candadoNotas[q](), 350); return; }
      try { localStorage.setItem("candadoPedir", q + "@" + Date.now()); } catch (e) {}
      aCerrar(); location.href = "/notas";
    };
    // 10-nov (D): «Volver a ver la guía»: borra el «No volver a mostrar» y la enseña ya (en Notas, pasando al calendario).
    // El aviso va en localStorage porque en la app Calendario y Notas son dos vistas ya cargadas: la del calendario
    // lo recoge con el evento «storage» (ver GUÍA); en el navegador, al cargar /cal.
    f.querySelector("#aguia").onclick = () => {
      try { localStorage.removeItem("guiaVista"); sessionStorage.removeItem("guia"); localStorage.setItem("guiaForzar", String(Date.now())); } catch (e) {}
      if (pagina !== "cal" || !verGuia) { location.href = "/cal"; return; }
      aCerrar(); setTimeout(verGuia, 350);
    };
    try {
      const app = window.Recordatorios, v = app && app.version && app.version();
      if (v) f.querySelector("#aacver").textContent = tr("a_ver", v);
    } catch (e) {}
    return f;
  }
  function aPintar() {
    const f = document.getElementById("afondo");
    if (!f) return;
    const t = leer() || "", a = ajLeer();
    for (const b of f.querySelectorAll("#atema button")) { const si = b.dataset.v === t; b.classList.toggle("este", si); b.setAttribute("aria-pressed", si); }
    for (const b of f.querySelectorAll("#aletra button")) { const si = Number(b.dataset.v) === Number(a.letra); b.classList.toggle("este", si); b.setAttribute("aria-pressed", si); }
    f.querySelector("#aaviso").value = JSON.stringify(a.aviso);
    f.querySelector("#anumsemana").checked = !!a.numsemana;
    f.querySelector("#alunasol").checked = !!a.lunasol;
    f.querySelector("#averhechos").checked = a.verhechos !== false;
    f.querySelector("#aalfinal").checked = a.alfinal !== false;
    f.querySelector("#asonidos").checked = !!a.sonidos;
    pintarFestivos(f, a);
    const app = window.Recordatorios;
    if (app && app.ajusteNat) try {
      f.querySelector("#ahoradia").value = app.ajusteNat("horaDia") || "07:00";
      f.querySelector("#aresumen").value = app.ajusteNat("resumen") === "no" ? "no" : (app.ajusteNat("horaResumen") || "08:00");
    } catch (e) {}
  }
  // 29-nov (D): región a la vista; país en «Ajustes avanzados». Las opciones salen de festivos.js
  function pintarFestivos(f, a) {
    const F = window.festivos, opc = (sel, pares, v) => {
      sel.replaceChildren(...pares.map(([c, n]) => { const o = document.createElement("option"); o.value = c; o.textContent = n; return o; }));
      sel.value = v;
    };
    f.querySelector("#afest").checked = a.festivos !== false;
    const regl = f.querySelector("#afestregl");
    if (!F || !F.listo()) { regl.hidden = true; return; }
    const auto = F.paisAuto(), p = F.pais();
    opc(f.querySelector("#afestpais"), [["", tr("a_fest_auto", F.nombrePais(auto))], ...F.paises()], a.festPais && a.festPais !== "" ? p : "");
    const regs = F.regiones(p), ra = F.regionAuto(p);
    regl.hidden = a.festivos === false || !regs.length;
    if (regs.length) {
      const nomRa = (regs.find(x => x[0] === ra) || [, tr("a_fest_nac")])[1];
      opc(f.querySelector("#afestreg"), [["", tr("a_fest_auto", nomRa)], ["-", tr("a_fest_nac")], ...regs],
        regs.some(x => x[0] === a.festRegion) || a.festRegion === "-" ? a.festRegion : "");
    }
  }
  let verGuia = null;   // la pone montar(): enseña la guía aunque se marcara «No volver a mostrar»
  const aAbierto = () => { const f = document.getElementById("afondo"); return !!f && !f.hidden; };
  // 29-nov (D): lo que hay en la papelera, con «Recuperar» y «Borrar para siempre» en cada cosa
  async function pintarPapelera() {
    const f = document.getElementById("afondo"), caja = f && f.querySelector("#apaplista");
    if (!caja || f.querySelector("#apapg").hidden) return;
    let l = [];
    try { l = await (await fetch("/cal/papelera")).json(); } catch (e) {}
    caja.textContent = "";
    f.querySelector("#apapvaciar").hidden = !l.length;
    if (!l.length) { const v = document.createElement("p"); v.className = "anota apapvacia"; v.textContent = tr("pap_vacia"); caja.append(v); return; }
    for (const c of l) {
      const fila = document.createElement("div"); fila.className = "acampo apap";
      const txt = document.createElement("div"); txt.className = "apaptxt";
      const t = document.createElement("b"); t.textContent = c.t; txt.append(t);
      const q = document.createElement("small"); q.textContent = tr("pap_quedan", c.quedan); txt.append(q);
      const rec = document.createElement("button"); rec.type = "button"; rec.className = "apaprec"; rec.textContent = tr("pap_recuperar");
      rec.onclick = async () => {
        rec.disabled = true;
        try { await fetch("/cal/restaurar", {method: "POST", body: c.id}); } catch (e) {}
        if (typeof window.cargar === "function") window.cargar();   // el calendario, al día
        pintarPapelera();
      };
      const del = document.createElement("button"); del.type = "button"; del.className = "apapdel";
      del.innerHTML = window.ICO ? window.ICO.borrar() : "🗑"; del.title = tr("pap_eliminar"); del.setAttribute("aria-label", tr("pap_eliminar"));
      del.onclick = async () => {
        if (!(await window.confirmarBorrar(c.t, tr("pap_eliminar")))) return;
        try { await fetch("/cal/eliminar", {method: "POST", body: c.id}); } catch (e) {}
        pintarPapelera();
      };
      fila.append(txt, rec, del); caja.append(fila);
    }
  }
  function aAbrir() {
    const f = aCaja(); aPintar(); pintarPapelera();
    f.hidden = false; requestAnimationFrame(() => f.classList.add("si"));
  }
  function aQuitar() { const f = document.getElementById("afondo"); if (f) { f.classList.remove("si"); f.hidden = true; aaQuitar(); } }
  const aaCapas = () => ["aacercaf", "aaccf"].map(i => document.getElementById(i)).filter(Boolean);   // «Acerca de» y «Accesibilidad»
  const aaAbierto = () => aAbierto() && aaCapas().some(a => !a.hidden);
  function aaQuitar() { for (const a of aaCapas()) a.hidden = true; }
  function aaCerrar() { if (history.state && history.state.acerca) history.back(); else aaQuitar(); }
  function aCerrar() { if (history.state && history.state.ajustes) history.back(); else aQuitar(); }
  // el gesto de atrás solo cierra Ajustes (se registra antes que los oyentes de las páginas y corta el aviso)
  window.addEventListener("popstate", ev => {
    if (!aAbierto() || bResolver || bTragar) return;
    ev.stopImmediatePropagation();
    if (aaAbierto()) aaQuitar(); else aQuitar(); });   // primero se cierra «Acerca de»   // 29-nov: con una ventana de confirmar encima, esa se cierra sola
  document.addEventListener("keydown", ev => {
    if (ev.key !== "Escape" || !aAbierto()) return;
    ev.stopImmediatePropagation(); ev.preventDefault();
    if (aaAbierto()) aaCerrar(); else aCerrar(); }, true);
  window.addEventListener("ajustes", aPintar);

  const MARCA_G = "url(\"data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'%3E%3Cpath d='M5 12.5l4.5 4.5L19 7.5' fill='none' stroke='white' stroke-width='3.2' stroke-linecap='round' stroke-linejoin='round'/%3E%3C/svg%3E\")";
  /* GUÍA DE BIENVENIDA (10-nov-2026): al abrir la app (en el calendario) se oscurece la pantalla menos el logo
     y una tarjeta explica que tocándolo se pasa a Notas o se entra en Ajustes.
     Sale cada vez que se abre la app hasta marcar «No volver a mostrar» (localStorage «guiaVista»);
     dentro de la misma sesión solo una vez (sessionStorage). Solo dentro de la app, no en el navegador de los PCs. */
  const CSS_GUIA = `
#gfondo { position: fixed; inset: 0; z-index: 70; opacity: 0; transition: opacity .2s ease; }
#gfondo.si { opacity: 1; }
#gfoco { position: absolute; border-radius: 18px; box-shadow: 0 0 0 3px var(--acento), 0 0 0 9999px rgba(0,0,0,.66); cursor: pointer;
  animation: glatido 1.6s ease-in-out infinite; }
@keyframes glatido { 50% { box-shadow: 0 0 0 7px color-mix(in srgb, var(--acento) 55%, transparent), 0 0 0 9999px rgba(0,0,0,.66); } }
#gcaja { position: absolute; left: 16px; right: 16px; max-width: 380px; background: var(--tarjeta); color: var(--texto);
  border: 2px solid var(--borde); border-radius: 20px; padding: 16px 16px 14px; box-shadow: 0 18px 50px rgba(0,0,0,.45); }
#gcaja::before { content: ""; position: absolute; top: -11px; left: var(--gflecha, 30px); width: 18px; height: 18px;
  background: var(--tarjeta); border-left: 2px solid var(--borde); border-top: 2px solid var(--borde); transform: rotate(45deg); border-radius: 4px 0 0 0; }
#gcaja h2 { margin: 0 0 8px; padding: 0 0 4px 10%; font-size: 1.15rem; font-weight: 800; border-bottom: 1px solid var(--borde); }
#gcaja p { margin: 0 0 12px; font-size: 1rem; line-height: 1.4; }
#gcaja .gdos { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; margin-bottom: 14px; }
#gcaja .gdos div { display: flex; align-items: center; gap: 8px; padding: 8px 10px; border-radius: 14px; background: var(--fondo); font-weight: 700; font-size: .95rem; }
#gcaja .gdos img, #gcaja .gdos svg { width: 30px; height: 32px; flex: none; }
#gcaja .gdos .ico { width: 30px; height: 30px; }
#gcaja .gpie { display: flex; align-items: center; justify-content: space-between; gap: 10px; }
#gcaja label { display: inline-flex; align-items: center; gap: 8px; font-size: .92rem; color: var(--suave); cursor: pointer;
  -webkit-user-select: none; user-select: none; }
#gcaja input[type=checkbox] { -webkit-appearance: none; appearance: none; position: relative; flex: none; width: 46px; height: 26px; min-width: 0; min-height: 0;
  margin: 0; padding: 0; border: 0; border-radius: 13px; background: color-mix(in srgb, var(--suave) 45%, var(--tarjeta)); cursor: pointer; transition: background .18s; }
#gcaja input[type=checkbox]::after { content: ""; position: absolute; top: 3px; left: 3px; width: 20px; height: 20px; border-radius: 50%;
  background: #fff; box-shadow: 0 1px 3px rgba(0,0,0,.3); transition: transform .18s; }
#gcaja input[type=checkbox]:checked { background: var(--acento); }
#gcaja input[type=checkbox]:checked::after { transform: translateX(20px); }
#gcaja label:has(input:checked) { color: var(--texto); }
#gcaja #gvale { flex: none; min-height: 46px; padding: 0 20px; border: 0; border-radius: 14px; background: var(--acento); color: var(--hoy-texto);
  font: inherit; font-weight: 800; cursor: pointer; }
@media (prefers-reduced-motion: reduce) { #gfondo { transition: none; } #gfoco { animation: none; } }`;
  function guiaInicio() {
    let ver = false;
    try {
      const forzar = !!localStorage.getItem("guiaForzar");   // pedida en Ajustes → «Volver a ver la guía» (también en el navegador)
      ver = pagina === "cal" && (forzar || (!!window.Recordatorios && !localStorage.getItem("guiaVista") && !sessionStorage.getItem("guia")));
      if (ver) localStorage.removeItem("guiaForzar");
    } catch (e) {}
    const bots = [...document.querySelectorAll(".vistas > .bico")];
    if (!ver || !bots.length || document.getElementById("gfondo")) return;
    try { sessionStorage.setItem("guia", "1"); } catch (e) {}
    const st = document.createElement("style"); st.textContent = CSS_GUIA; document.head.append(st);
    const f = document.createElement("div"); f.id = "gfondo";
    f.innerHTML = `<div id="gfoco"></div>
      <div id="gcaja" role="dialog" aria-modal="true" aria-labelledby="gtit">
        <h2 id="gtit">${tr("g_titulo")}</h2>
        <p>${tr("g_texto")}</p>
        <div class="gdos"><div><img src="${R}/logo-notas.svg" alt="">${tr("m_notas")}</div><div>${ICO.lupa()}${tr("buscar")}</div><div>${RUEDA}${tr("m_ajustes")}</div><div>${ICO.puntos()}${tr("g_vistas")}</div></div>
        <div class="gpie"><label><input type="checkbox" id="gnomas" role="switch">${tr("g_nomas")}</label><button type="button" id="gvale">${tr("g_vale")}</button></div>
      </div>`;
    document.body.append(f);
    // con la letra grande (zoom en <html>) las medidas del logo llegan ya agrandadas: se deshace para colocar
    const colocar = () => {
      const rs = bots.map(b => b.getBoundingClientRect()).filter(x => x.width);
      if (!rs.length) return;
      const r0 = {left: Math.min(...rs.map(x => x.left)), top: Math.min(...rs.map(x => x.top)), right: Math.max(...rs.map(x => x.right)), bottom: Math.max(...rs.map(x => x.bottom))};
      const r = {left: r0.left, top: r0.top, bottom: r0.bottom, width: r0.right - r0.left, height: r0.bottom - r0.top};
      const z = Number(html.style.zoom) || 1, m = 6;
      const foco = f.querySelector("#gfoco"), caja = f.querySelector("#gcaja");
      Object.assign(foco.style, {left: (r.left / z - m) + "px", top: (r.top / z - m) + "px", width: (r.width / z + 2 * m) + "px", height: (r.height / z + 2 * m) + "px"});
      caja.style.top = (r.bottom / z + m + 16) + "px";
      caja.style.setProperty("--gflecha", Math.max(14, r.left / z + r.width / z / 2 - 16 - 9) + "px");
    };
    colocar();
    window.addEventListener("resize", colocar);
    requestAnimationFrame(() => f.classList.add("si"));
    const cerrar = luego => {
      try { if (f.querySelector("#gnomas").checked) localStorage.setItem("guiaVista", "1"); } catch (e) {}
      window.removeEventListener("resize", colocar);
      f.remove();
      if (luego) luego();
    };
    f.querySelector("#gvale").onclick = () => cerrar();
    f.querySelector("#gfoco").onclick = () => cerrar();   // tocar el logo: como se explica, se abre el menú
    f.querySelector("#gvale").focus();
  }

  function montar() {
    const st = document.createElement("style"); st.textContent = CSS; document.head.append(st);
    aplicar();
    // botones de la barra de arriba. [data-ir] = pasar a Notas o al Calendario
    for (const b of document.querySelectorAll(".vistas [data-ir]")) {
      if (b.dataset.ir === "/cal" && !hayCal) { b.remove(); continue; }
      b.innerHTML = `<img src="${R}/${b.dataset.ir === "/cal" ? "logo" : "logo-notas"}.svg" alt="">`;
      b.onclick = () => { location.href = b.dataset.ir; };
    }
    const ba = document.getElementById("bajustes");
    if (ba) {
      ba.innerHTML = RUEDA;
      ba.onclick = () => { history.pushState(Object.assign({}, history.state, {ajustes: 1}), ""); aAbrir(); };
    }
    if (history.state && (history.state.menu || history.state.ajustes)) history.replaceState(Object.assign({}, history.state, {menu: 0, ajustes: 0}), "");
    verGuia = () => guiaInicio();
    setTimeout(verGuia, 400);   // guía de bienvenida (ver GUÍA)
    // pedida desde Ajustes en Notas (la otra vista de la app): enseñarla aquí al pasar al calendario
    window.addEventListener("storage", ev => { if (ev.key === "guiaForzar" && ev.newValue) setTimeout(verGuia, 350); });
  }
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", montar); else montar();

  /* CONFIRMAR BORRAR (calendario y notas): ventana en el centro, como el menú.
     Uso: if (await confirmarBorrar("Fisio", "Esta cita")) { …borrar… }
     Cancelar, tocar fuera, Escape o el gesto de atrás → false; «Eliminar» (en rojo) → true.
     El gesto de atrás solo cierra esta ventana: el aviso no les llega a las páginas
     (este oyente se registra antes que los suyos y corta el evento). */
  let bResolver = null, bResultado = false, bTragar = false;
  function bAcabar() {
    const f = document.getElementById("bfondo");
    f.classList.remove("si"); f.hidden = true;
    const r = bResolver; bResolver = null;
    if (r) r(bResultado);
  }
  function bCerrar(si) {
    if (!bResolver || bTragar) return;
    bResultado = si;
    // quitar el paso del historial que puso la ventana y responder cuando ya se haya quitado,
    // para que la página no se líe con su propio historial (notas abiertas, formularios)
    if (history.state && history.state.borrar) {
      bTragar = true; history.back();
      setTimeout(() => { if (bTragar) { bTragar = false; bAcabar(); } }, 500);   // por si no llega el aviso
    } else bAcabar();
  }
  window.addEventListener("popstate", ev => {
    if (bTragar) { bTragar = false; ev.stopImmediatePropagation(); bAcabar(); return; }
    if (bResolver) { ev.stopImmediatePropagation(); bResultado = false; bAcabar(); }   // atrás = cancelar
  });
  document.addEventListener("keydown", ev => {
    if (ev.key === "Escape" && bResolver) { ev.stopImmediatePropagation(); ev.preventDefault(); bCerrar(false); }
  }, true);

  const diaLargo = d => { try { return tr("dia_largo", new Date(d + "T12:00:00")); } catch (e) { return d; } };
  function bCaja() {
    let f = document.getElementById("bfondo");
    if (!f) {
      f = document.createElement("div"); f.id = "bfondo"; f.hidden = true;
      f.innerHTML = `<div id="bcaja" role="alertdialog" aria-modal="true" aria-labelledby="btit">
        ${window.ICO.borrar()}
        <h2 id="btit"></h2>
        <p class="bque"></p><p class="bque2"></p>
        <div class="bbotones"><button id="bno" type="button">${tr("cancelar")}</button><button id="bsi" type="button">${tr("b_eliminar")}</button><button id="bsi2" type="button" hidden></button></div></div>`;
      document.body.append(f);
      f.addEventListener("click", ev => { if (ev.target === f) bCerrar(false); });
      f.querySelector("#bno").onclick = () => bCerrar(false);
    }
    f.querySelector("#bcaja").classList.remove("neutro");
    return f;
  }
  function bAbrir(f) {
    return new Promise(res => {
      bResolver = res; bResultado = false;
      f.hidden = false; requestAnimationFrame(() => f.classList.add("si"));
      history.pushState(Object.assign({}, history.state, {borrar: 1}), "");
      f.querySelector("#bno").focus();
    });
  }
  window.confirmarBorrar = function (nombre, que, nota) {   // 29-nov: `nota` cambia «No se puede deshacer» (papelera)
    if (bResolver) return Promise.resolve(false);
    const f = bCaja();
    f.querySelector("#btit").textContent = tr("b_titulo");
    f.querySelector(".bque2").textContent = nota || tr("b_nodeshacer");
    f.querySelector(".bbotones").classList.remove("serie");
    const si = f.querySelector("#bsi"); si.textContent = tr("b_eliminar"); si.onclick = () => bCerrar(true);
    f.querySelector("#bsi2").hidden = true;
    const n = (nombre || "").trim();
    f.querySelector(".bque").textContent = n ? `${que || tr("b_se_eliminara")}: ${tr("comillas", n.length > 80 ? n.slice(0, 80) + "…" : n)}` : (que || "");
    f.querySelector(".bque").hidden = !n && !que;
    return bAbrir(f);
  };
  // Algo que se repite: «esta» (solo esa vez) | «siguientes» (esa y las que vienen después) | false (cancelar)
  window.confirmarBorrarVez = function (nombre, dia) {
    if (bResolver) return Promise.resolve(false);
    const f = bCaja();
    f.querySelector("#btit").textContent = tr("b_que_borrar");
    const n = (nombre || "").trim();
    f.querySelector(".bque").textContent = n ? tr("comillas", n.length > 80 ? n.slice(0, 80) + "…" : n) : "";
    f.querySelector(".bque").hidden = !n;
    f.querySelector(".bque2").textContent = tr("b_se_repite", diaLargo(dia));
    f.querySelector(".bbotones").classList.add("serie");
    const a = f.querySelector("#bsi"); a.textContent = tr("b_solo_esta"); a.onclick = () => bCerrar("esta");
    const b = f.querySelector("#bsi2"); b.hidden = false; b.textContent = tr("b_esta_sig"); b.onclick = () => bCerrar("siguientes");
    return bAbrir(f);
  };
  // 29-nov: cumpleaños de los contactos: true = traerlos | false (cancelar). `nombres` = los primeros, de muestra
  window.preguntarCumples = function (n, ya, nombres) {
    if (bResolver) return Promise.resolve(false);
    const f = bCaja();
    f.querySelector("#bcaja").classList.add("neutro");
    f.querySelector("#btit").textContent = tr("cc_titulo", n);
    const muestra = (nombres || []).join(", ") + (n > (nombres || []).length ? "…" : "");
    f.querySelector(".bque").textContent = muestra; f.querySelector(".bque").hidden = !muestra;
    f.querySelector(".bque2").textContent = tr("cc_nota") + (ya > 0 ? " " + tr("cc_ya", ya) : "");
    f.querySelector(".bbotones").classList.remove("serie");
    const si = f.querySelector("#bsi"); si.textContent = tr("cc_traer"); si.onclick = () => bCerrar(true);
    f.querySelector("#bsi2").hidden = true;
    return bAbrir(f);
  };
  // 29-nov: al importar un .ics con cosas ya pasadas: «futuras» (recomendado) | «todas» | false (cancelar)
  window.preguntarPasadas = function (n) {
    if (bResolver) return Promise.resolve(false);
    const f = bCaja();
    f.querySelector("#bcaja").classList.add("neutro");
    f.querySelector("#btit").textContent = tr("p_titulo");
    f.querySelector(".bque").textContent = tr("p_cuantas", n); f.querySelector(".bque").hidden = false;
    f.querySelector(".bque2").textContent = tr("p_nota");
    f.querySelector(".bbotones").classList.add("serie");
    const a = f.querySelector("#bsi"); a.textContent = tr("p_futuras"); a.onclick = () => bCerrar("futuras");
    const b = f.querySelector("#bsi2"); b.hidden = false; b.textContent = tr("p_todas"); b.onclick = () => bCerrar("todas");
    return bAbrir(f);
  };
  // 10-nov (D): casilla «Importante» junto al título (calendario y notas). Por dentro lo importante sigue siendo
  // el título TODO EN MAYÚSCULAS (así lo entienden el PC y lo ya guardado): con la casilla marcada el título se ve
  // y se guarda en mayúsculas; si se escribe en mayúsculas a mano, la casilla se marca sola.
  // Uso: const imp = casillaImportante(input, casilla, alCambiar?); imp.poner() al abrir; imp.texto() al guardar.
  const letrasImp = t => [...(t || "")].filter(c => /\p{L}/u.test(c));
  const esImportante = t => { const l = letrasImp(t); return l.length >= 3 && l.every(c => c === c.toUpperCase() && c !== c.toLowerCase()); };
  const MARCA = "url(\"data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'%3E%3Cpath d='M5 12.5l4.5 4.5L19 7.5' fill='none' stroke='white' stroke-width='3.2' stroke-linecap='round' stroke-linejoin='round'/%3E%3C/svg%3E\")";
  const CSS_IMP = `
.enmayus { text-transform: uppercase; }
.enmayus::placeholder { text-transform: none; }
/* con #eimp para ganar a los estilos de los formularios (#editar label, #editar input) */
label.cimp:has(> #eimp) { display: inline-flex; align-items: center; gap: 9px; align-self: flex-start; justify-self: start; width: auto;
  padding: 6px 4px; font-size: .95rem; font-weight: 700; color: var(--suave); cursor: pointer;
  -webkit-user-select: none; user-select: none; -webkit-tap-highlight-color: transparent; }
label.cimp > #eimp { -webkit-appearance: none; appearance: none; position: relative; width: 46px; height: 26px; min-height: 0; padding: 0; margin: 0;
  flex: none; border: 0; border-radius: 13px; background: color-mix(in srgb, var(--suave) 45%, var(--tarjeta)); cursor: pointer; transition: background .18s; }
label.cimp > #eimp::after { content: ""; position: absolute; top: 3px; left: 3px; width: 20px; height: 20px; border-radius: 50%;
  background: #fff; box-shadow: 0 1px 3px rgba(0,0,0,.3); transition: transform .18s; }
label.cimp > #eimp:checked { background: var(--rojo); }
label.cimp > #eimp:checked::after { transform: translateX(20px); }
label.cimp:has(> #eimp:checked) { color: var(--rojo); }`;
  let cssImpPuesto = false;
  window.casillaImportante = function (inp, cb, alCambiar) {
    if (!cssImpPuesto) { cssImpPuesto = true; const st = document.createElement("style"); st.textContent = CSS_IMP; document.head.append(st); }
    let antes = null, puesto = null;   // para volver al texto de antes si se desmarca sin haber escrito nada
    const pintar = () => { inp.classList.toggle("enmayus", cb.checked); inp.setAttribute("autocapitalize", cb.checked ? "characters" : "sentences"); };
    inp.addEventListener("input", () => { if (!cb.checked && esImportante(inp.value)) { cb.checked = true; antes = null; pintar(); } });
    cb.addEventListener("change", () => {
      if (cb.checked) { antes = inp.value; inp.value = puesto = inp.value.toLocaleUpperCase("es"); }
      else if (antes !== null && inp.value === puesto) inp.value = antes;
      else { const t = inp.value.toLocaleLowerCase("es"); inp.value = t.charAt(0).toLocaleUpperCase("es") + t.slice(1); }
      if (!cb.checked) antes = puesto = null;
      pintar();
      if (alCambiar) alCambiar();
    });
    return {
      poner() { cb.checked = esImportante(inp.value); antes = puesto = null; pintar(); },
      texto() { return cb.checked ? inp.value.toLocaleUpperCase("es") : inp.value; },
    };
  };
})();

