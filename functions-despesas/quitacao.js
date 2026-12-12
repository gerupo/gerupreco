"use strict";

function repartir(total, pesos) {
  const soma = pesos.reduce((valor, [, peso]) => valor + peso, 0n);
  if (soma <= 0n) throw new Error("Não há saldo a receber.");
  const linhas = pesos.map(([uid, peso]) => {
    const produto = total * peso;
    return { uid, valor: produto / soma, resto: produto % soma };
  });
  let sobra = total - linhas.reduce((valor, linha) => valor + linha.valor, 0n);
  linhas.sort((a, b) => a.resto === b.resto ? (a.uid < b.uid ? -1 : 1) : a.resto > b.resto ? -1 : 1);
  for (const linha of linhas) {
    if (sobra-- <= 0n) break;
    linha.valor++;
  }
  return linhas.filter(linha => linha.valor > 0n);
}

function destinosDaDespesa(pagamentos, consumo, uid) {
  const pessoas = [...new Set([...Object.keys(pagamentos), ...Object.keys(consumo)])].sort();
  const saldos = pessoas.map(pessoa => {
    const pagos = pagamentos[pessoa] ?? 0;
    const usados = consumo[pessoa] ?? 0;
    if (![pagos, usados].every(valor => Number.isSafeInteger(valor) && valor >= 0))
      throw new Error("Os valores deste lançamento precisam ser conferidos.");
    return [pessoa, BigInt(pagos) - BigInt(usados)];
  });
  if (saldos.reduce((soma, [, saldo]) => soma + saldo, 0n) !== 0n)
    throw new Error("Os saldos do lançamento não fecham.");
  const credores = new Map(saldos.filter(([, saldo]) => saldo > 0n));
  // A ordem fixa permite que a última dívida absorva os centavos que restam.
  for (const [devedor, saldo] of saldos) {
    if (saldo >= 0n) continue;
    const parcelas = repartir(-saldo, [...credores]);
    if (devedor === uid) return Object.fromEntries(parcelas.map(p => [p.uid, Number(p.valor)]));
    for (const parcela of parcelas) credores.set(parcela.uid, credores.get(parcela.uid) - parcela.valor);
  }
  return {};
}

function escalar(valor, origem, destino, taxa) {
  const decimal = /^(\d+)(?:\.(\d+))?(?:e([+-]?\d+))?$/i.exec(taxa);
  if (!decimal) throw new Error("Cotação inválida.");
  const [, inteira, fracao = "", expoente = "0"] = decimal;
  const casas = Number(expoente) - fracao.length + destino - origem;
  if (!Number.isInteger(casas) || Math.abs(casas) > 50) throw new Error("Cotação inválida.");
  const fator = BigInt(inteira + fracao);
  if (fator <= 0n) throw new Error("Cotação inválida.");
  const numerador = BigInt(valor) * fator * 10n ** BigInt(Math.max(casas, 0));
  const divisor = 10n ** BigInt(Math.max(-casas, 0));
  const resultado = Number((numerador + divisor / 2n) / divisor);
  if (!Number.isSafeInteger(resultado)) throw new Error("Conversão fora do intervalo permitido.");
  return resultado;
}

function distribuirPagamento(valor, destinos) {
  return Object.fromEntries(repartir(BigInt(valor), Object.entries(destinos).map(([uid, parte]) => [uid, BigInt(parte)]))
    .map(parcela => [parcela.uid, Number(parcela.valor)]));
}

module.exports = { destinosDaDespesa, escalar, distribuirPagamento };
