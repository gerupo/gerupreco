"use strict";

const test = require("node:test");
const assert = require("node:assert");

const { run } = require("../src/run");

const NOW = Date.parse("2026-08-30T12:00:00.000Z");

function offer(price) {
  return {
    valor: price,
    datahora: new Date(NOW - 3600 * 1000).toISOString(),
    estabelecimento: { codigo: "RtInPjHg_rKUd9EhwlYL74zWzYX1qZREiE3gidg1rqw", nm_fan: "MUFFATAO" },
  };
}

/**
 * Firestore de mentira: so o que a rodada usa - ler tres colecoes e gravar um
 * lote de updates. Os updates ficam expostos para o teste conferir campo a
 * campo o que teria sido gravado.
 */
function fakeDb(collections, { batchFails = false, rejectDoc = null } = {}) {
  const updates = [];

  return {
    updates,
    collection(name) {
      return {
        async get() {
          const docs = Object.entries(collections[name] || {}).map(([id, data]) => ({
            id,
            data: () => data,
          }));
          return { docs };
        },
        doc: (id) => ({
          collection: name,
          id,
          async update(values) {
            if (id === rejectDoc) {
              throw new Error("NOT_FOUND: documento apagado");
            }
            updates.push({ id, values });
          },
        }),
      };
    },
    batch() {
      const pending = [];

      return {
        update(ref, values) {
          pending.push({ id: ref.id, values });
        },
        async commit() {
          if (batchFails) {
            throw new Error("NOT_FOUND: um dos documentos nao existe mais");
          }
          updates.push(...pending);
        },
      };
    },
  };
}

function fakeMessaging(behavior = () => {}) {
  const sent = [];

  return {
    sent,
    async send(payload) {
      await behavior(payload);
      sent.push(payload);
      return "ok";
    },
  };
}

function fakeLogger() {
  const lines = { info: [], warn: [], error: [] };

  return {
    lines,
    info: (line) => lines.info.push(line),
    warn: (line) => lines.warn.push(line),
    error: (line) => lines.error.push(line),
  };
}

function trackedProduct(extra = {}) {
  return {
    t1: {
      barCode: "7891150067646",
      description: "Omo liquido",
      targetPrice: 70,
      active: true,
      lastNotifiedPrice: null,
      ...extra,
    },
  };
}

test("queda ate o alvo vira alerta no topico geral", async () => {
  const db = fakeDb({ tracking: trackedProduct() });
  const messaging = fakeMessaging();
  const logger = fakeLogger();

  const summary = await run({
    db,
    messaging,
    logger,
    now: NOW,
    search: async () => ({ offers: [offer("64.79")], discarded: 0 }),
  });

  assert.strictEqual(summary.notified, 1);
  assert.strictEqual(messaging.sent.length, 1);
  assert.strictEqual(messaging.sent[0].topic, "geral");
  assert.match(messaging.sent[0].notification.title, /Omo liquido/);
  // Titulo e texto vao nos dois lugares: o sistema desenha a partir do
  // notification com o app fechado, o servico desenha a partir do data.
  assert.strictEqual(messaging.sent[0].data.body, messaging.sent[0].notification.body);
  assert.strictEqual(messaging.sent[0].data.barCode, "7891150067646");
  assert.strictEqual(messaging.sent[0].android.notification.channelId, "price_alerts");

  assert.deepStrictEqual(db.updates, [
    { id: "t1", values: { lastCheckedAt: NOW, lastNotifiedPrice: 64.79, lastNotifiedAt: NOW } },
  ]);
});

test("escopo particular vai para o token do aparelho", async () => {
  const db = fakeDb({
    tracking: trackedProduct({ scope: "PARTICULAR", deviceId: "android-id-1" }),
    device: { "android-id-1": { fcmToken: "token-do-aparelho" } },
  });
  const messaging = fakeMessaging();

  await run({
    db,
    messaging,
    logger: fakeLogger(),
    now: NOW,
    search: async () => ({ offers: [offer("64.79")], discarded: 0 }),
  });

  assert.strictEqual(messaging.sent[0].token, "token-do-aparelho");
  assert.strictEqual(messaging.sent[0].topic, undefined);
});

test("alerta particular sem token nao vira alerta geral", async () => {
  const db = fakeDb({ tracking: trackedProduct({ scope: "PARTICULAR", deviceId: "sumiu" }) });
  const messaging = fakeMessaging();
  const logger = fakeLogger();

  await run({
    db,
    messaging,
    logger,
    now: NOW,
    search: async () => ({ offers: [offer("64.79")], discarded: 0 }),
  });

  assert.strictEqual(messaging.sent.length, 0);
  assert.strictEqual(logger.lines.warn.length, 1);
  // Continua armado: a proxima rodada tenta de novo quando o token voltar.
  assert.deepStrictEqual(db.updates, [{ id: "t1", values: { lastCheckedAt: NOW } }]);
});

test("envio falho deixa o alerta armado", async () => {
  const db = fakeDb({ tracking: trackedProduct() });
  const messaging = fakeMessaging(() => {
    throw new Error("FCM fora do ar");
  });
  const logger = fakeLogger();

  const summary = await run({
    db,
    messaging,
    logger,
    now: NOW,
    search: async () => ({ offers: [offer("64.79")], discarded: 0 }),
  });

  assert.strictEqual(summary.notified, 0);
  assert.deepStrictEqual(db.updates, [{ id: "t1", values: { lastCheckedAt: NOW } }]);
  assert.strictEqual(logger.lines.error.length, 1);
});

test("consulta que falha nao avalia o produto", async () => {
  const db = fakeDb({ tracking: trackedProduct({ lastNotifiedPrice: 64.79 }) });
  const logger = fakeLogger();

  const summary = await run({
    db,
    messaging: fakeMessaging(),
    logger,
    now: NOW,
    search: async () => {
      throw new Error("HTTP 503");
    },
  });

  assert.strictEqual(summary.failed, 1);
  assert.strictEqual(summary.checked, 0);
  // Sem update nenhum: tratar erro como "sem oferta" rearmaria o alerta.
  assert.deepStrictEqual(db.updates, []);
  assert.strictEqual(logger.lines.error.length, 1);
});

test("descarte de registros forjados aparece no log", async () => {
  const db = fakeDb({ tracking: trackedProduct() });
  const logger = fakeLogger();

  const summary = await run({
    db,
    messaging: fakeMessaging(),
    logger,
    now: NOW,
    search: async () => ({ offers: [], discarded: 12 }),
  });

  assert.strictEqual(summary.discarded, 12);
  assert.match(logger.lines.warn[0], /forjado/);
  // Sem esse aviso, IP marcado e "nenhum produto atingiu o alvo" sao o mesmo
  // silencio.
  assert.strictEqual(summary.notified, 0);
});

test("mesmo codigo de barras em dois rastreamentos consulta uma vez so", async () => {
  const db = fakeDb({
    tracking: {
      t1: { barCode: "789", description: "Omo", targetPrice: 70, active: true },
      t2: { barCode: "789", description: "Omo do outro aparelho", targetPrice: 60, active: true },
    },
  });

  let calls = 0;

  const summary = await run({
    db,
    messaging: fakeMessaging(),
    logger: fakeLogger(),
    now: NOW,
    search: async () => {
      calls++;
      return { offers: [offer("64.79")], discarded: 0 };
    },
  });

  assert.strictEqual(calls, 1);
  assert.strictEqual(summary.checked, 2);
  assert.strictEqual(summary.notified, 1);
});

test("pausado e sem alvo nao gastam consulta", async () => {
  const db = fakeDb({
    tracking: {
      t1: { barCode: "789", targetPrice: 70, active: false },
      t2: { barCode: "790", active: true },
    },
  });

  let calls = 0;

  const summary = await run({
    db,
    messaging: fakeMessaging(),
    logger: fakeLogger(),
    now: NOW,
    search: async () => {
      calls++;
      return { offers: [], discarded: 0 };
    },
  });

  assert.strictEqual(calls, 0);
  assert.strictEqual(summary.checked, 0);
});

test("lote de gravacao que falha nao leva os outros produtos junto", async () => {
  // Basta o usuario apagar um rastreamento enquanto a rodada consultava a API
  // para o update daquele documento derrubar o lote inteiro - e os alertas ja
  // teriam sido enviados, entao o mesmo aviso sairia de novo na proxima rodada.
  const db = fakeDb(
    {
      tracking: {
        t1: { barCode: "789", description: "Omo", targetPrice: 70, active: true },
        apagado: { barCode: "790", description: "Sumiu", targetPrice: 70, active: true },
      },
    },
    { batchFails: true, rejectDoc: "apagado" }
  );
  const logger = fakeLogger();

  await run({
    db,
    messaging: fakeMessaging(),
    logger,
    now: NOW,
    search: async () => ({ offers: [offer("64.79")], discarded: 0 }),
  });

  assert.deepStrictEqual(db.updates.map((update) => update.id), ["t1"]);
  assert.strictEqual(logger.lines.warn.length, 1);
  assert.strictEqual(logger.lines.error.length, 1);
});

test("produto de grupo usa o alvo do grupo e cita o grupo no alerta", async () => {
  const db = fakeDb({
    tracking: {
      t1: { barCode: "789", description: "Skol lata", targetPrice: 1, groupId: "g1", active: true },
    },
    trackingGroup: { g1: { name: "Cervejas", targetPrice: 4.5, active: true } },
  });
  const messaging = fakeMessaging();

  await run({
    db,
    messaging,
    logger: fakeLogger(),
    now: NOW,
    search: async () => ({ offers: [offer("3.99")], discarded: 0 }),
  });

  assert.strictEqual(messaging.sent.length, 1);
  assert.match(messaging.sent[0].notification.body, /Grupo Cervejas/);
});

/** Um jogo da Xbox, lido ao meio-dia de Brasilia, ja lido antes. */
function trackedGame(extra = {}) {
  return {
    g1: {
      site: "XBOX",
      url: "https://www.xbox.com/pt-BR/games/store/a-plague-tale-requiem/9nd0jvb184xl",
      description: "A Plague Tale: Requiem",
      targetPrice: 50,
      intervalHours: 24,
      startHour: 12,
      active: true,
      lastCheckedAt: NOW - 24 * 3600 * 1000,
      lastNotifiedPrice: null,
      ...extra,
    },
  };
}

/** 12:00 em Brasilia, a hora do trackedGame. NOW e 09:00. */
const NOON = Date.parse("2026-08-30T15:00:00.000Z");

test("link de loja no alvo vira alerta com o link, e grava o preco lido", async () => {
  const db = fakeDb({ tracking: trackedGame() });
  const messaging = fakeMessaging();
  const reads = [];

  const summary = await run({
    db,
    messaging,
    logger: fakeLogger(),
    now: NOON,
    search: async () => assert.fail("a Nota Parana nao tem o que consultar"),
    readExternal: async (site, url) => {
      reads.push(site);
      return { price: 49.9, title: "A Plague Tale: Requiem" };
    },
  });

  assert.deepStrictEqual(reads, ["XBOX"]);
  assert.strictEqual(summary.notified, 1);
  assert.strictEqual(summary.external, 1);
  assert.match(messaging.sent[0].notification.body, /R\$ 49,90 na Xbox Store/);
  // O toque no alerta abre o site: o url e contrato com o app, como o barCode.
  assert.strictEqual(messaging.sent[0].data.url, trackedGame().g1.url);
  assert.strictEqual(messaging.sent[0].data.barCode, "");

  assert.deepStrictEqual(db.updates, [
    {
      id: "g1",
      values: { lastCheckedAt: NOON, currentPrice: 49.9, checkError: null, lastNotifiedPrice: 49.9, lastNotifiedAt: NOON },
    },
  ]);
});

test("link fora do horario dele nao e lido", async () => {
  const db = fakeDb({ tracking: trackedGame() });

  const summary = await run({
    db,
    messaging: fakeMessaging(),
    logger: fakeLogger(),
    now: NOW,
    search: async () => ({ offers: [], discarded: 0 }),
    readExternal: async () => assert.fail("09:00 nao e a hora deste jogo"),
  });

  assert.strictEqual(summary.checked, 0);
});

test("rodada manual le todo link, e rodada fora do horario da Nota Parana a deixa de fora", async () => {
  const db = fakeDb({ tracking: { ...trackedProduct(), ...trackedGame() } });
  let searched = 0;
  let read = 0;

  await run({
    db,
    messaging: fakeMessaging(),
    logger: fakeLogger(),
    now: NOW,
    notaParanaRound: false,
    allExternal: true,
    search: async () => {
      searched++;
      return { offers: [], discarded: 0 };
    },
    readExternal: async () => {
      read++;
      return { price: 299.95, title: "x" };
    },
  });

  assert.strictEqual(searched, 0);
  assert.strictEqual(read, 1);
});

test("falha de leitura e gravada para a tela, sem mexer no preco nem no aviso", async () => {
  const db = fakeDb({ tracking: trackedGame({ currentPrice: 299.95, lastNotifiedPrice: 49 }) });

  const summary = await run({
    db,
    messaging: fakeMessaging(),
    logger: fakeLogger(),
    now: NOON,
    readExternal: async () => {
      throw new Error("a pagina da Xbox mudou de formato (estado nao encontrado)");
    },
  });

  assert.strictEqual(summary.failed, 1);
  assert.deepStrictEqual(db.updates, [
    { id: "g1", values: { checkError: "a pagina da Xbox mudou de formato (estado nao encontrado)" } },
  ]);
});

test("nome vazio no cadastro vem do site, e nome escrito nao e trocado", async () => {
  const db = fakeDb({
    tracking: {
      ...trackedGame({ description: "" }),
      g2: { ...trackedGame().g1, description: "Meu nome" },
    },
  });
  const messaging = fakeMessaging();

  await run({
    db,
    messaging,
    logger: fakeLogger(),
    now: NOON,
    readExternal: async () => ({ price: 299.95, title: "A Plague Tale: Requiem" }),
  });

  assert.strictEqual(db.updates.find((u) => u.id === "g1").values.description, "A Plague Tale: Requiem");
  assert.strictEqual("description" in db.updates.find((u) => u.id === "g2").values, false);
});

test("grupo misto: o alvo do grupo vale para o jogo e para o produto do mercado", async () => {
  const db = fakeDb({
    tracking: {
      ...trackedProduct({ groupId: "grp", targetPrice: 1 }),
      ...trackedGame({ groupId: "grp", targetPrice: 1 }),
    },
    trackingGroup: { grp: { name: "Promocoes", targetPrice: 100, active: true } },
  });
  const messaging = fakeMessaging();

  await run({
    db,
    messaging,
    logger: fakeLogger(),
    now: NOON,
    search: async () => ({ offers: [offer("64.79")], discarded: 0 }),
    readExternal: async () => ({ price: 59.97, title: "x" }),
  });

  assert.strictEqual(messaging.sent.length, 2);
  assert.ok(messaging.sent.every((m) => /Grupo Promocoes/.test(m.notification.body)));
});

test("a imagem do site so e gravada quando muda", async () => {
  const db = fakeDb({
    tracking: {
      ...trackedGame(),
      g2: { ...trackedGame().g1, imageUrl: "https://img/1" },
    },
  });

  await run({
    db,
    messaging: fakeMessaging(),
    logger: fakeLogger(),
    now: NOON,
    readExternal: async () => ({ price: 299.95, title: "x", imageUrl: "https://img/1" }),
  });

  assert.strictEqual(db.updates.find((u) => u.id === "g1").values.imageUrl, "https://img/1");
  assert.strictEqual("imageUrl" in db.updates.find((u) => u.id === "g2").values, false);
});
