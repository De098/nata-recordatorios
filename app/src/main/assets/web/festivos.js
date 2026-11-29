// 29-nov (D): festivos sin internet. Datos: date-holidays (© commenthol, CC BY-SA 4.0), ya calculados de 2020 a 2045
// en festivos/PAÍS.json (los genera herramientas/festivos/generar.mjs). Solo los «oficiales» (día libre).
// País por defecto: el del móvil (es-MX → México); si el móvil no dice país, el del idioma. Región por defecto: la de la capital.
// Ajustes: festivos (sí/no), festPais y festRegion ("" = automático; festRegion "-" = solo los nacionales).
(() => {
  "use strict";
  const POR_IDIOMA = {es: "ES", ca: "ES", eu: "ES", gl: "ES", en: "GB", fr: "FR", de: "DE", it: "IT", pt: "PT"};
  const REG_IDIOMA = {ca: "CT", eu: "PV", gl: "GA"};   // catalán → Barcelona, euskera → País Vasco, gallego → Galicia
  const CAPITAL = {ES: "MD", AD: "07", EC: "P", GT: "1", BO: "L", SV: "SS", US: "DC", GB: "ENG", CA: "ON", AU: "ACT",
    NZ: "WGN", BE: "BRU", CH: "BE", DE: "BE", AT: "9", IT: "62", BR: "DF"};
  let indice = null, pedidoIndice = null;
  const datos = {}, pedidos = {};
  const leer = k => (window.ajustes ? window.ajustes.leer(k) : null);
  const movil = () => {
    for (const l of (navigator.languages && navigator.languages.length ? navigator.languages : [navigator.language || ""])) {
      const [len, pa] = String(l || "").replace("_", "-").split("-");
      if (len) return {len: len.toLowerCase(), pais: (pa || "").toUpperCase()};
    }
    return {len: "en", pais: ""};
  };
  const ir = (ruta, cb) => fetch(ruta).then(r => r.ok ? r.json() : null).catch(() => null).then(cb);
  const base = () => "/cal/festivos/";   // la app los sirve desde assets/web/festivos (MainActivity.servir)
  function cargarIndice() {
    if (indice || pedidoIndice) return;
    pedidoIndice = ir(base() + "indice.json", j => { indice = j || {}; window.dispatchEvent(new Event("festivos")); });
  }
  cargarIndice();
  /** País automático (del móvil); null si aún no se ha leído la lista. */
  function paisAuto() {
    if (!indice) return null;
    const m = movil();
    if (m.pais && indice[m.pais]) return m.pais;
    return POR_IDIOMA[m.len] || "GB";
  }
  function pais() { const p = leer("festPais"); return p && indice && indice[p] ? p : paisAuto(); }
  function regionAuto(p) {
    const m = movil();
    const r = p === "ES" && REG_IDIOMA[m.len] ? REG_IDIOMA[m.len] : CAPITAL[p] || "";
    return indice && indice[p] && indice[p].regiones[r] ? r : "";
  }
  function region(p) {
    const r = leer("festRegion");
    if (r === "-") return "";
    if (r && indice && indice[p] && indice[p].regiones[r]) return r;
    return regionAuto(p);
  }
  const idioma = () => (typeof IDIOMA === "string" ? IDIOMA : "es");
  const nombre = n => (n && (n[idioma()] || n.es || Object.values(n)[0])) || "";
  const cache = {};   // "ES|MD|2026" → {"0101": "Año Nuevo", …}
  /** Festivo de un día ("2026-12-25") o "" (si el país aún se está cargando, avisa con el evento «festivos» al tenerlo). */
  function de(fecha) {
    if (leer("festivos") === false || !indice) return "";
    const p = pais(); if (!p) return "";
    const d = datos[p];
    if (!d) {
      if (!pedidos[p]) pedidos[p] = ir(base() + p + ".json", j => { datos[p] = j || {pais: {}, regiones: {}, nombres: []}; window.dispatchEvent(new Event("festivos")); });
      return "";
    }
    const a = fecha.slice(0, 4), r = region(p), k = `${p}|${r}|${a}|${idioma()}`;
    if (!cache[k]) {
      let l = (d.pais[a] || []).slice();
      const x = r && d.regiones[r] && d.regiones[r][a];
      if (x) l = l.filter(e => !x[1].includes(e.split(":")[0])).concat(x[0]);
      const m = {};
      for (const e of l) { const [mmdd, i] = e.split(":"); const n = nombre(d.nombres[+i]); m[mmdd] = m[mmdd] ? m[mmdd] + " · " + n : n; }
      cache[k] = m;
    }
    return cache[k][fecha.slice(5, 7) + fecha.slice(8, 10)] || "";
  }
  window.festivos = {
    de,
    /** Para Ajustes: lista de países [[código, nombre]] ordenada, el automático y el elegido. */
    paises: () => indice ? Object.entries(indice).map(([c, v]) => [c, nombre(v.nombre)]).sort((x, y) => x[1].localeCompare(y[1])) : [],
    paisAuto, pais,
    nombrePais: c => indice && indice[c] ? nombre(indice[c].nombre) : c,
    /** Regiones del país [[código, nombre]]; vacía si el país no tiene. */
    regiones: p => indice && indice[p] ? Object.entries(indice[p].regiones).map(([c, n]) => [c, nombre(n)]).sort((x, y) => x[1].localeCompare(y[1])) : [],
    regionAuto, region,
    listo: () => !!indice,
  };
})();
