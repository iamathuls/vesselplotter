const API = "https://www.aisfriends.com/api/public/v1";

export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    if (request.method === "OPTIONS") return new Response(null, { headers: cors() });
    const match = url.pathname.match(/^\/vessel\/(\d{7})$/);
    if (request.method !== "GET" || !match) return json({ error: "Use GET /vessel/{7-digit-IMO}" }, 404);
    if (!env.AISFRIENDS_TOKEN) return json({ error: "Cloudflare secret AISFRIENDS_TOKEN is not configured." }, 503);

    const imo = match[1];
    const cache = caches.default;
    const cacheKey = new Request(url.origin + "/_vessel/" + imo);
    const cached = await cache.match(cacheKey);
    if (cached) return cached;

    const headers = {
      Authorization: "Bearer " + env.AISFRIENDS_TOKEN,
      Accept: "application/json"
    };

    try {
      const latestRows = await cachedJson(cache, ctx, url.origin, "/_latest/" + imo,
        API + "/vessels/latest-position?imo=" + imo, headers, 120);
      const vessel = latestRows.find(row => String(row.imo) === imo) || latestRows[0];
      if (!vessel) return json({ error: "AIS Friends has no position record for IMO " + imo }, 404);

      const [portRows, destinationRows] = await Promise.all([
        cachedJson(cache, ctx, url.origin, "/_ports/" + imo,
          API + "/vessels/port-calls?imo=" + imo, headers, 900).catch(() => []),
        cachedJson(cache, ctx, url.origin, "/_destinations/" + imo,
          API + "/vessels/destination-reports?imo=" + imo, headers, 900).catch(() => [])
      ]);

      const departure = portRows
        .filter(row => row.departure)
        .sort((a, b) => Date.parse(b.departure) - Date.parse(a.departure))[0] || null;
      const destinationReport = destinationRows[0] || null;

      const lat = numberOrNull(vessel.latitude);
      const lon = numberOrNull(vessel.longitude);
      const name = vessel.name || vessel.reported_name || vessel.vessel_name || "Unknown vessel";
      const destination = destinationReport?.port_name ||
        destinationReport?.reported_destination || vessel.destination_port ||
        vessel.ais_destination || null;
      const eta = destinationReport?.eta || vessel.eta || null;
      const [imageUrl, nearby] = await Promise.all([
        findShipImage(name),
        reversePlace(lat, lon)
      ]);

      const result = json({
        vessel: {
          name,
          imo: String(vessel.imo || imo),
          category: vessel.detailed_type || vessel.type || "Vessel",
          lat,
          lon,
          sog: numberOrNull(vessel.speed_over_ground),
          destination,
          eta,
          positionTs: vessel.report_timestamp || (vessel.epoch_timestamp ? new Date(Number(vessel.epoch_timestamp) * 1000).toISOString() : null),
          heading: numberOrNull(vessel.true_heading) ?? numberOrNull(vessel.course_over_ground),
          aisDestination: vessel.ais_destination || null
        },
        departure: departure ? {
          portName: departure.port_name || departure.locode || "Unknown port",
          departedAt: departure.departure
        } : null,
        imageUrl,
        nearby
      });
      result.headers.set("Cache-Control", "public, max-age=120");
      ctx.waitUntil(cache.put(cacheKey, result.clone()));
      return result;
    } catch (error) {
      return json({ error: "AIS Friends request failed: " + String(error.message || error).slice(0, 180) }, 502);
    }
  }
};

async function cachedJson(cache, ctx, origin, key, target, headers, ttl) {
  const cacheKey = new Request(origin + key);
  const cached = await cache.match(cacheKey);
  if (cached) return cached.json();

  const response = await fetch(target, { headers });
  if (!response.ok) throw new Error("AIS Friends returned HTTP " + response.status + " for " + new URL(target).pathname);
  const data = await response.json();
  const rows = Array.isArray(data) ? data : (Array.isArray(data.data) ? data.data : (Array.isArray(data.items) ? data.items : []));
  const stored = new Response(JSON.stringify(rows), {
    headers: { "Content-Type": "application/json", "Cache-Control": "public, max-age=" + ttl }
  });
  ctx.waitUntil(cache.put(cacheKey, stored.clone()));
  return rows;
}

function numberOrNull(value) {
  if (value === null || value === undefined || value === "") return null;
  const n = Number(value);
  return Number.isFinite(n) ? n : null;
}

async function findShipImage(name) {
  if (!name) return null;
  try {
    const url = new URL("https://commons.wikimedia.org/w/api.php");
    url.search = new URLSearchParams({
      action: "query", generator: "search", gsrsearch: '"' + name + '" ship',
      gsrnamespace: "6", gsrlimit: "1", prop: "imageinfo", iiprop: "url",
      iiurlwidth: "1200", format: "json", origin: "*"
    });
    const response = await fetch(url, { headers: { "User-Agent": "VesselPlotter/1.0 (ship information app)" } });
    const data = await response.json();
    const pages = Object.values(data.query?.pages || {});
    return pages[0]?.imageinfo?.[0]?.thumburl || pages[0]?.imageinfo?.[0]?.url || null;
  } catch (_) { return null; }
}

async function reversePlace(lat, lon) {
  if (lat == null || lon == null) return null;
  try {
    const url = new URL("https://nominatim.openstreetmap.org/reverse");
    url.search = new URLSearchParams({ format: "jsonv2", lat: String(lat), lon: String(lon), zoom: "5" });
    const response = await fetch(url, { headers: { "User-Agent": "VesselPlotter/1.0 (ship information app)" } });
    const data = await response.json();
    const address = data.address || {};
    return address.island || address.sea || address.ocean || address.state || address.country || data.name || null;
  } catch (_) { return null; }
}

function cors() {
  return {
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Methods": "GET, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type",
    "Access-Control-Max-Age": "86400"
  };
}
function json(value, status = 200) {
  return new Response(JSON.stringify(value), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8", ...cors() }
  });
}
