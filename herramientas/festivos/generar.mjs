// Genera un JSON por país con los festivos «public» de 2020 a 2045, a partir de date-holidays
// (código ISC, datos CC-BY-SA-4.0, © commenthol).
// Uso: cd herramientas/festivos && npm install && node generar.mjs ../../app/src/main/assets/web/festivos
import Holidays from "date-holidays";
import fs from "node:fs";
const SALIDA = process.argv[2];
const PAISES = "ES AD MX CO AR PE CL VE EC GT CU BO DO HN PY SV NI CR PA UY PR US GB IE CA AU NZ FR BE CH LU MC DE AT LI IT SM VA PT BR AO MZ".split(" ");
const IDIOMAS = ["es", "en", "fr", "ca", "de", "it", "pt", "eu", "gl"];
const A0 = 2020, A1 = 2045;
// nombres de festivo mal escritos en date-holidays
const ARREGLO_NOMBRE = {"La inmaculada concepción": "Inmaculada Concepción", "Dia de Cataluña": "Día de Cataluña"};
// nombres de región que date-holidays deja en inglés
const ARREGLOS = {ES: {CM: {es: "Castilla-La Mancha", gl: "Castilla-La Mancha", eu: "Gaztela-Mantxa", ca: "Castella-La Manxa", fr: "Castille-La Manche", it: "Castiglia-La Mancia", pt: "Castela-Mancha", de: "Kastilien-La Mancha"},
  MC: {es: "Región de Murcia", gl: "Rexión de Murcia", eu: "Murtziako Erregioa", ca: "Regió de Múrcia"}}};
const base = new Holidays();
const indice = {};
for (const p of PAISES) {
  const nombres = [], clave = new Map();
  const idNombre = porIdioma => { const k = JSON.stringify(porIdioma); if (!clave.has(k)) { clave.set(k, nombres.length); nombres.push(porIdioma); } return clave.get(k); };
  const lista = (pais, reg) => {
    const out = {};
    for (let a = A0; a <= A1; a++) {
      const h = {};
      for (const l of IDIOMAS) {
        const hd = new Holidays(pais, reg, {languages: [l], types: ["public"]});
        for (const x of hd.getHolidays(a, l)) if (x.type === "public") {
          const k = x.date.slice(5, 10).replace("-", "");
          const n = ARREGLO_NOMBRE[x.name] || x.name, o = (h[k] ||= {});
          // dos festivos el mismo día: los dos (salvo «X» y «X (día sustituto)»: se queda «X»)
          o[l] = !o[l] ? n : o[l].startsWith(n) ? n : n.startsWith(o[l]) ? o[l] : o[l] + " · " + n;
        }
      }
      out[a] = Object.entries(h).map(([k, n]) => {
        const c = {}; for (const l of IDIOMAS) if (n[l] && n[l] !== n.es) c[l] = n[l]; c.es = n.es || Object.values(n)[0];
        return k + ":" + idNombre(c);
      });
    }
    return out;
  };
  const nac = lista(p);
  const regiones = {}, nomReg = {};
  const st = base.getStates(p, "es") || {};
  for (const [r, nr] of Object.entries(st)) {
    const rl = lista(p, r), dif = {};
    for (let a = A0; a <= A1; a++) {
      const mas = rl[a].filter(x => !nac[a].includes(x)), menos = nac[a].filter(x => !rl[a].includes(x));
      if (mas.length || menos.length) dif[a] = [mas, menos.map(x => x.split(":")[0])];
    }
    regiones[r] = dif;
    nomReg[r] = {}; for (const l of IDIOMAS) nomReg[r][l] = (base.getStates(p, l) || {})[r] || nr;
  }
  for (const [r, n] of Object.entries(ARREGLOS[p] || {})) if (nomReg[r]) Object.assign(nomReg[r], n);
  const nomPais = {}; for (const l of IDIOMAS) nomPais[l] = base.getCountries(l)[p];
  indice[p] = {nombre: nomPais, regiones: nomReg};
  fs.writeFileSync(`${SALIDA}/${p}.json`, JSON.stringify({desde: A0, hasta: A1, nombres, pais: nac, regiones}));
}
fs.writeFileSync(`${SALIDA}/indice.json`, JSON.stringify(indice));
