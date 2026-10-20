"use strict";

const test = require("node:test");
const assert = require("node:assert");

const { nextRunAt, slotOf, isNotaParanaSlot, isDue, format } = require("../src/schedule");

/** Brasilia e UTC-3, entao 09/12/15/18 locais sao 12/15/18/21 em UTC. */
function utc(iso) {
  return Date.parse(iso);
}

test("a proxima rodada e a proxima hora cheia", () => {
  assert.strictEqual(
    nextRunAt(utc("2026-08-31T13:30:00Z")),
    utc("2026-08-31T14:00:00Z")
  );
});

test("na hora cheia, devolve a seguinte e nao ela mesma", () => {
  // Sem o "estritamente depois", o daemon agendaria um timeout de zero e
  // entraria em laco na virada da hora.
  assert.strictEqual(
    nextRunAt(utc("2026-08-31T15:00:00Z")),
    utc("2026-08-31T16:00:00Z")
  );
});

test("vira o mes e o ano sem ajuda", () => {
  assert.strictEqual(
    nextRunAt(utc("2026-12-31T23:30:00Z")),
    utc("2027-01-01T00:00:00Z")
  );
});

test("timer adiantado em milissegundos ainda pertence a hora cheia", () => {
  assert.strictEqual(slotOf(utc("2026-08-31T14:59:59.998Z")), utc("2026-08-31T15:00:00Z"));
  assert.strictEqual(slotOf(utc("2026-08-31T15:00:04.312Z")), utc("2026-08-31T15:00:00Z"));
});

test("a Nota Parana so entra nos quatro horarios de sempre", () => {
  const consulted = [];

  for (let hour = 0; hour < 24; hour++) {
    const slot = utc("2026-08-31T03:00:00Z") + hour * 3600 * 1000;
    if (isNotaParanaSlot(slot)) {
      consulted.push(hour);
    }
  }

  assert.deepStrictEqual(consulted, [9, 12, 15, 18]);
});

/** Horas de Brasilia em que o rastreamento seria lido, ao longo de um dia. */
function dueHours(tracking) {
  const hours = [];

  for (let hour = 0; hour < 24; hour++) {
    if (isDue(tracking, utc("2026-08-31T03:00:00Z") + hour * 3600 * 1000)) {
      hours.push(hour);
    }
  }

  return hours;
}

const CHECKED = { lastCheckedAt: utc("2026-08-30T15:00:00Z") };

test("uma vez por dia, ao meio-dia", () => {
  assert.deepStrictEqual(dueHours({ ...CHECKED, intervalHours: 24, startHour: 12 }), [12]);
});

test("o intervalo conta a partir da hora de inicio, dando a volta no dia", () => {
  assert.deepStrictEqual(dueHours({ ...CHECKED, intervalHours: 6, startHour: 12 }), [0, 6, 12, 18]);
});

test("de hora em hora pega todas", () => {
  assert.strictEqual(dueHours({ ...CHECKED, intervalHours: 1, startHour: 7 }).length, 24);
});

test("intervalo fora da lista cai em uma vez por dia, e hora ausente no meio-dia", () => {
  assert.deepStrictEqual(dueHours({ ...CHECKED, intervalHours: 5 }), [12]);
  assert.deepStrictEqual(dueHours({ ...CHECKED, intervalHours: "abc", startHour: 30 }), [12]);
});

test("quem nunca foi lido entra na proxima rodada, seja qual for o horario", () => {
  assert.strictEqual(dueHours({ intervalHours: 24, startHour: 12 }).length, 24);
});

test("leitura que falhou volta para a agenda normal", () => {
  // Senao um link quebrado seria consultado toda hora, para sempre.
  assert.deepStrictEqual(
    dueHours({ intervalHours: 24, startHour: 12, checkError: "produto nao encontrado" }),
    [12]
  );
});

test("o rotulo sai em hora de Brasilia", () => {
  assert.strictEqual(format(utc("2026-08-31T15:00:00Z")), "31/08/2026 12:00 (Brasilia)");
  // Virada de dia: 01:00 UTC ainda e o dia anterior no Brasil.
  assert.strictEqual(format(utc("2026-09-01T01:00:00Z")), "31/08/2026 22:00 (Brasilia)");
});
