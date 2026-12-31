// Where the first release works. Requests outside are refused, which also
// protects the free allowances from strangers.
export const INDIA = { south: 6, north: 37.6, west: 68, east: 97.6 };

// Indian airports asked for a weather report. A code that stops reporting is
// simply missing from the reply, so an outdated entry does no harm.
export const AIRPORTS = `VOBL VOBG VABB VIDP VOMM VECC VOHS VOHY VAAH VAPO VIJP VILK VOCI VOTV VOCL
VOCB VOMD VOTR VOML VOVZ VOBZ VOTP VEGT VEPT VEBS VERC VEBD VEAT VEIM VERP VANP VABP VAID VAJB VASU
VABO VOGO VOGA VEBN VIAR VICG VIDN VISR VIJU VIJO VAUD VIAG VEGY VOKN VARK VOMY VOHB VOBM VOCP VORY
VAAU VIGG VEAB VEGK VEDG VEJS VEMN`.split(/\s+/);

// Phase 1 test cities, each judged at its main airport.
export const TEST_CITIES = [
  { city: "Bengaluru", station: "VOBL" }, { city: "Mumbai", station: "VABB" },
  { city: "Delhi", station: "VIDP" }, { city: "Chennai", station: "VOMM" },
  { city: "Kolkata", station: "VECC" }, { city: "Hyderabad", station: "VOHS" },
  { city: "Ahmedabad", station: "VAAH" }, { city: "Guwahati", station: "VEGT" },
  { city: "Kochi", station: "VOCI" }, { city: "Lucknow", station: "VILK" },
];

// Areas are a 0.1 degree grid, about 11 km. The exact position is dropped here.
export function area(lat, lon) {
  const y = Math.round(lat * 10), x = Math.round(lon * 10);
  return { id: `${y}_${x}`, lat: y / 10, lon: x / 10 };
}

export const covered = (lat, lon) =>
  lat >= INDIA.south && lat <= INDIA.north && lon >= INDIA.west && lon <= INDIA.east;

export function km(a, b) {
  const r = Math.PI / 180, dy = (b.lat - a.lat) * r, dx = (b.lon - a.lon) * r;
  const h = Math.sin(dy / 2) ** 2 + Math.cos(a.lat * r) * Math.cos(b.lat * r) * Math.sin(dx / 2) ** 2;
  return 12742 * Math.asin(Math.sqrt(h));
}
