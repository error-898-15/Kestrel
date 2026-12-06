export class WatchPartyRoom {
  constructor(state) {
    this.state = state;
    this.sessions = new Set();
  }

  async fetch(request) {
    if (request.headers.get("Upgrade") !== "websocket") {
      return new Response("Kestrel Watch Party Relay Active", { status: 200 });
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
    const match = url.pathname.match(/^\/room\/([A-Z0-9]{6})$/i);
    if (!match) {
      return new Response("Usage: wss://<host>/room/<6-CHAR-CODE>", { status: 400 });
    }
    const id = env.WATCH_PARTY_ROOMS.idFromName(match[1].toUpperCase());
    return env.WATCH_PARTY_ROOMS.get(id).fetch(request);
  },
};
