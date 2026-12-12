const API = "https://wingo-marine.com/api/public/v1";

export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    if (request.method === "OPTIONS") return new Response(null, { headers: cors() });
    const match = url.pathname.match(/^\/vessel\/(\d{7})$/);
    if (request.method !== "GET" || !match) return json({ error: "Use GET /vessel/{7-digit-IMO}" }, 404);
    if (!env.AIS_API_KEY) return json({ error: "Server AIS_API_KEY secret is not configured." }, 503);

    const imo = match[1];
    const cache = caches.default;
    const cacheKey = new Request(url.toString(), request);
    const cached = await cache.match(cacheKey);
    if (cached) return cached;

    const headers = { "X-API-Key": env.AIS_API_KEY, "Accept": "application/json" };
    const detailResponse = await fetch(API + "/vessels/" + imo, { headers });
    if (!detailResponse.ok) return json({ error: "AIS provider returned HTTP " + detailResponse.status }, detailResponse.status);
    const vessel = await detailResponse.json();

    let departure = null;
    try {
      const callsKey = new Request(url.origin + "/_port-calls/" + imo);
      let callsResponse = await cache.match(callsKey);
      if (!callsResponse) {
        const callsUrl = new URL(API + "/vessels/" + imo + "/port-calls");
        callsUrl.searchParams.set("from", "2026-11-24");
        callsUrl.searchParams.set("to", new Date().toISOString());
        const upstream = await fetch(callsUrl, { headers });
        if (upstream.ok) {
          callsResponse = new Response(await upstream.text(), {
            headers: { "Content-Type": "application/json", "Cache-Control": "public, max-age=21600" }
          });
          ctx.waitUntil(cache.put(callsKey, callsResponse.clone()));
        }
      }
      if (callsResponse) {
        const calls = await callsResponse.json();
        const rows = Array.isArray(calls) ? calls : (calls.items || []);
        departure = rows.filter(call => call.departedAt)
          .sort((a, b) => Date.parse(b.departedAt) - Date.parse(a.departedAt))[0] || null;
      }
    } catch (_) { /* Departure data is optional. */ }

    const [imageUrl, nearby] = await Promise.all([
      findShipImage(vessel.name),
      reversePlace(vessel.lat, vessel.lon)
    ]);
    const result = json({ vessel, departure, imageUrl, nearby });
    result.headers.set("Cache-Control", "public, max-age=180");
    ctx.waitUntil(cache.put(cacheKey, result.clone()));
    return result;
  }
};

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
