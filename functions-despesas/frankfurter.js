"use strict";

async function consultar(origem, destino) {
  const url = new URL("https://api.frankfurter.app/latest");
  url.search = new URLSearchParams({ from: origem, to: destino });
  const resposta = await fetch(url, { signal: AbortSignal.timeout(7000) });
  if ([400, 404, 422].includes(resposta.status)) return null;
  if (!resposta.ok) throw new Error("Falha na consulta de câmbio.");
  const dados = JSON.parse(await resposta.text(), (chave, valor, contexto) =>
    typeof valor === "number" ? contexto.source : valor);
  return dados.rates?.[destino] ? { taxa: dados.rates[destino], dataCotacao: dados.date } : null;
}

module.exports = { consultar };
