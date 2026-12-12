"use strict";
const { test } = require("node:test");
const assert = require("node:assert/strict");
const { destinosDaDespesa, escalar, distribuirPagamento } = require("./quitacao");

test("divide entre credores proporcionalmente e preserva o saldo de cada um", () => {
  const pagamentos = { ana: 4, bruno: 2 };
  const consumo = { carla: 1, diego: 5 };
  assert.deepEqual(destinosDaDespesa(pagamentos, consumo, "carla"), { ana: 1 });
  assert.deepEqual(destinosDaDespesa(pagamentos, consumo, "diego"), { bruno: 2, ana: 3 });
  assert.deepEqual(distribuirPagamento(1001, { ana: 3, bruno: 2 }), { ana: 601, bruno: 400 });
});

test("converte em menor unidade com arredondamento decimal exato", () => {
  assert.equal(escalar(12000, 2, 2, "6.20"), 74400);
  assert.equal(escalar(100, 2, 0, "149.5"), 150);
  assert.equal(escalar(100, 2, 3, "3.8449e-1"), 384);
  assert.throws(() => escalar(100, 2, 2, "0"), /inválida/);
  assert.throws(() => destinosDaDespesa({ ana: 100 }, { bruno: 99 }, "bruno"), /não fecham/);
});
