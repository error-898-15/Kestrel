// Kestrel Watch Party Cloudflare Worker Relay
// Supports:
//  - WebSocket room relay:     wss://<host>/room/<6-CHAR-CODE>
//  - Live public directory:    GET  https://<host>/public-rooms
//  - Register/heartbeat room:  POST https://<host>/public-rooms/register
//  - Unregister public room:   POST https://<host>/public-rooms/unregister
//  - Inspect single room info: GET  https://<host>/room/<6-CHAR-CODE>/info

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type",
};

const PUBLIC_ROOM_TTL_MS = 75_000;

export class WatchPartyRoom {
  constructor(state) {
    this.state = state;
    this.sessions = new Set();
    // Used when this Durable Object instance acts as "__PUBLIC_DIRECTORY__"
    this.publicRooms = new Map();
  }

  pruneExpiredRooms(now) {
    for (const [code, room] of this.publicRooms.entries()) {
      if (!room || now - (room.updatedAtEpochMs || 0) > PUBLIC_ROOM_TTL_MS) {
        this.publicRooms.delete(code);
      }
    }
  }

  async fetch(request) {
    const url = new URL(request.url);

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }

    // --- Singleton Public Lobby Directory Endpoints ---
    if (url.pathname === "/public-rooms" && request.method === "GET") {
      const now = Date.now();
      this.pruneExpiredRooms(now);
      const list = Array.from(this.publicRooms.values())
        .sort((a, b) => (b.memberCount - a.memberCount) || (b.updatedAtEpochMs - a.updatedAtEpochMs));
      return new Response(JSON.stringify({ rooms: list }), {
        status: 200,
        headers: { "Content-Type": "application/json", ...CORS_HEADERS },
      });
    }

    if (url.pathname === "/public-rooms/register" && request.method === "POST") {
      try {
        const body = await request.json();
        const code = String(body.roomCode || "").toUpperCase().replace(/[^A-Z0-9]/g, "").slice(0, 6);
        if (code.length !== 6 || body.isPublic === false) {
          return new Response(JSON.stringify({ ok: false, error: "Invalid or private room" }), {
            status: 400,
            headers: { "Content-Type": "application/json", ...CORS_HEADERS },
          });
        }
        const now = Date.now();
        this.pruneExpiredRooms(now);
        const entry = {
          roomCode: code,
          roomName: String(body.roomName || "Public Watch Party").trim().slice(0, 40) || "Public Watch Party",
          hostName: String(body.hostName || "Host").trim().slice(0, 28) || "Host",
          mediaTitle: String(body.mediaTitle || "").trim().slice(0, 60),
          memberCount: Math.max(1, Math.min(8, Number(body.memberCount) || 1)),
          maxSeats: Math.max(2, Math.min(16, Number(body.maxSeats) || 8)),
          updatedAtEpochMs: now,
        };
        this.publicRooms.set(code, entry);
        return new Response(JSON.stringify({ ok: true, room: entry }), {
          status: 200,
          headers: { "Content-Type": "application/json", ...CORS_HEADERS },
        });
      } catch (_) {
        return new Response(JSON.stringify({ ok: false, error: "Malformed JSON" }), {
          status: 400,
          headers: { "Content-Type": "application/json", ...CORS_HEADERS },
        });
      }
    }

    if (url.pathname === "/public-rooms/unregister" && request.method === "POST") {
      try {
        const body = await request.json();
        const code = String(body.roomCode || "").toUpperCase().replace(/[^A-Z0-9]/g, "").slice(0, 6);
        if (code) this.publicRooms.delete(code);
      } catch (_) {
        // ignore
      }
      return new Response(JSON.stringify({ ok: true }), {
        status: 200,
        headers: { "Content-Type": "application/json", ...CORS_HEADERS },
      });
    }

    // --- Single Room Live Info (Active Socket Count) ---
    if (url.pathname.endsWith("/info") && request.method === "GET") {
      return new Response(
        JSON.stringify({
          activeConnections: this.sessions.size,
          status: "active",
        }),
        {
          status: 200,
          headers: { "Content-Type": "application/json", ...CORS_HEADERS },
        }
      );
    }

    // --- WebSocket Room Relay ---
    if (request.headers.get("Upgrade") !== "websocket") {
      return new Response("Kestrel Watch Party Relay Active", { status: 200, headers: CORS_HEADERS });
    }

    const pair = new WebSocketPair();
    const [client, server] = Object.values(pair);
    server.accept();
    this.sessions.add(server);

    server.addEventListener("message", (event) => {
      for (const peer of this.sessions) {
        if (peer !== server && peer.readyState === 1) {
          try {
            peer.send(event.data);
          } catch (_) {
            this.sessions.delete(peer);
          }
        }
      }
    });

    const cleanup = () => this.sessions.delete(server);
    server.addEventListener("close", cleanup);
    server.addEventListener("error", cleanup);

    return new Response(null, { status: 101, webSocket: client });
  }
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }

    // Public Watch Party directory endpoints share one global Durable Object instance
    if (
      url.pathname === "/public-rooms" ||
      url.pathname === "/public-rooms/register" ||
      url.pathname === "/public-rooms/unregister"
    ) {
      const dirId = env.WATCH_PARTY_ROOMS.idFromName("__PUBLIC_DIRECTORY__");
      return env.WATCH_PARTY_ROOMS.get(dirId).fetch(request);
    }

    const infoMatch = url.pathname.match(/^\/room\/([A-Z0-9]{6})\/info$/i);
    if (infoMatch) {
      const id = env.WATCH_PARTY_ROOMS.idFromName(infoMatch[1].toUpperCase());
      return env.WATCH_PARTY_ROOMS.get(id).fetch(request);
    }

    const match = url.pathname.match(/^\/room\/([A-Z0-9]{6})$/i);
    if (!match) {
      return new Response(
        "Kestrel Watch Party Relay — Usage: wss://<host>/room/<6-CHAR-CODE> | GET /public-rooms",
        { status: 400, headers: CORS_HEADERS }
      );
    }

    const id = env.WATCH_PARTY_ROOMS.idFromName(match[1].toUpperCase());
    return env.WATCH_PARTY_ROOMS.get(id).fetch(request);
  },
};
