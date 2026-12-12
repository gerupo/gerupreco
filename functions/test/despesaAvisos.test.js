"use strict";
const { test } = require("node:test");
const assert = require("node:assert/strict");
const { enviarAviso } = require("../src/despesaAvisos");

test("exclui todos os aparelhos do autor e inclui ação e destino", async () => {
  const conta = { autor: "ana", participantes: ["ana", "bia"], nomes: { ana: "Ana" } };
  const doc = {
    data: () => conta,
    get: campo => conta[campo],
    ref: { collection: () => ({ doc: () => ({ get: async () => ({ get: () => "consumo" }) }) }) },
  };
  const aparelhos = [{ uid: "ana", token: "a1" }, { uid: "ana", token: "a2" }, { uid: "bia", token: "b1" }];
  const db = { collection: nome => nome === "despesaContas" ? { doc: () => ({ get: async () => doc }) }
    : { where: (_, __, uids) => ({ get: async () => ({ docs: aparelhos.filter(d => uids.includes(d.uid))
      .map(d => ({ data: () => d })) }) }) } };
  let removido = false;
  const enviado = [];
  await enviarAviso(db, { send: async mensagem => enviado.push(mensagem) }, { id: "aviso",
    data: () => ({ conta: "despesa", autor: "ana", evento: "evento" }),
    ref: { delete: async () => { removido = true; } } });
  assert.deepEqual(enviado.map(m => m.token), ["b1"]);
  assert.equal(enviado[0].notification.body, "Ana atualizou o consumo.");
  assert.equal(enviado[0].data.despesa, "despesa");
  assert.equal(removido, true);
});
