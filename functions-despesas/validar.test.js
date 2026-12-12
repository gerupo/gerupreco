"use strict";

const { test } = require("node:test");
const assert = require("node:assert/strict");
const { validar } = require("./validar");

function despesa(pagamentos, campos = {}) {
  return { id: "despesa", grupo: "grupo", participantes: ["ana", "bia"], pagamentos,
    cupom: JSON.stringify({ data: "2026-12-11", restaurante: "Táxi", moeda: "BRL",
      escala: 2, total: 10001, ajuste: 0, partes: { ana: 0, bia: 1000 }, ...campos }) };
}

test("aceita partes zero, peso acima de 999 e múltiplos pagadores", () => {
  assert.equal(validar(despesa({ ana: 7000, bia: 3001 })).total, 10001);
});

test("rejeita pagamentos vazios, negativos, fracionários ou com soma errada", () => {
  for (const pagamentos of [{}, { ana: 9999 }, { ana: 10002, bia: -1 }, { ana: 10000.5, bia: 0.5 }]) {
    assert.throws(() => validar(despesa(pagamentos)), /pagamento/);
  }
});

test("valida unidade de moeda e soma dos itens", () => {
  const campos = { moeda: "JPY", escala: 0, total: 71, partes: null, itens: [{ nome: "Chá", quantidade: 2, total: 71 }] };
  assert.equal(validar(despesa({ ana: 71 }, campos)).total, 71);
  assert.throws(() => validar(despesa({ ana: 71 }, { ...campos, escala: 2 })), /decimais/);
  assert.throws(() => validar(despesa({ ana: 72 }, { ...campos, total: 72 })), /soma/);
});

test("confere o valor unitário do modo unitário e aceita total indivisível", () => {
  const cupom = { partes: null, total: 101, itens: [{ nome: "Água", quantidade: 3, total: 101 }] };
  assert.equal(validar(despesa({ ana: 101 }, cupom)).total, 101);
  cupom.itens[0].precoUnitario = 34;
  assert.throws(() => validar(despesa({ ana: 101 }, cupom)), /quantidades/);
  cupom.total = cupom.itens[0].total = 102;
  assert.equal(validar(despesa({ ana: 102 }, cupom)).total, 102);
});
