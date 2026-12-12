"use strict";

function validar(dados) {
  const { id, grupo, cupom, participantes, pagamentos } = dados || {};
  if (![id, grupo].every(valor => typeof valor === "string" && /^[\w-]{1,128}$/.test(valor)) ||
      typeof cupom !== "string" || !Array.isArray(participantes) || !participantes.length ||
      new Set(participantes).size !== participantes.length ||
      participantes.some(uid => typeof uid !== "string" || !uid || uid.includes("/")) ||
      !pagamentos || typeof pagamentos !== "object" || Array.isArray(pagamentos))
    throw new Error("Confira a despesa e as pessoas envolvidas.");
  const conta = JSON.parse(cupom, (chave, valor, contexto) => {
    if (typeof valor === "number" && !Number.isSafeInteger(valor) && /^-?\d+$/.test(contexto.source))
      return BigInt(contexto.source);
    return valor;
  });
  const { moeda, escala, total, ajuste, partes, itens, data, restaurante } = conta;
  if (typeof restaurante !== "string" || !restaurante.trim() ||
      typeof data !== "string" || !/^\d{4}-\d{2}-\d{2}$/.test(data) ||
      new Date(data).toISOString().slice(0, 10) !== data ||
      typeof moeda !== "string" || !/^[A-Z]{3}$/.test(moeda) ||
      !Number.isSafeInteger(total) || total <= 0 || !Number.isSafeInteger(ajuste))
    throw new Error("Confira o nome, a data, a moeda e o valor da despesa.");
  const casas = new Intl.NumberFormat("en", { style: "currency", currency: moeda }).resolvedOptions().maximumFractionDigits;
  if (escala !== casas) throw new Error("Confira as casas decimais da moeda.");
  const valores = Object.values(pagamentos);
  if (!valores.length || valores.some(valor => !Number.isSafeInteger(valor) || valor <= 0) ||
      valores.reduce((soma, valor) => soma + BigInt(valor), 0n) !== BigInt(total))
    throw new Error("A soma dos pagamentos deve ser igual ao total e incluir um pagador.");
  if (partes != null) {
    if (typeof partes !== "object" || Array.isArray(partes) ||
        Object.keys(partes).length !== participantes.length ||
        participantes.some(uid => !Object.hasOwn(partes, uid) ||
          !(Number.isSafeInteger(partes[uid]) || typeof partes[uid] === "bigint") ||
          partes[uid] < 0 || partes[uid] > 9223372036854775807n) ||
        !Object.values(partes).some(peso => peso > 0))
      throw new Error("Informe partes inteiras a partir de zero e ao menos uma parte positiva.");
  } else {
    if (!Array.isArray(itens) || !itens.length || itens.some(item => !item || typeof item.nome !== "string" ||
        !item.nome.trim() || !Number.isSafeInteger(item.quantidade) || item.quantidade < 1 || item.quantidade > 999 ||
        !Number.isSafeInteger(item.total) || item.total <= 0 ||
        (item.precoUnitario != null && (!Number.isSafeInteger(item.precoUnitario) || item.precoUnitario <= 0 ||
          BigInt(item.precoUnitario) * BigInt(item.quantidade) !== BigInt(item.total)))) ||
        itens.reduce((soma, item) => soma + BigInt(item.total), BigInt(ajuste)) !== BigInt(total))
      throw new Error("Confira as quantidades e a soma dos itens.");
  }
  return conta;
}

module.exports = { validar };
