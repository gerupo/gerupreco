"use strict";

const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { destinosDaDespesa, escalar, distribuirPagamento } = require("./quitacao");

function acesso(auth, id) {
  if (auth?.token.firebase?.sign_in_provider !== "google.com")
    throw new HttpsError("unauthenticated", "Entre com sua conta Google.");
  if (typeof id !== "string" || !/^[\w-]{1,128}$/.test(id))
    throw new HttpsError("invalid-argument", "Despesa inválida.");
}

function pendencias(doc, uid) {
  const conta = doc.data();
  if (!conta || !conta.participantes.includes(uid))
    throw new HttpsError("permission-denied", "Você precisa participar desta despesa.");
  if (!conta.fechada || conta.quitacoes?.[uid])
    throw new HttpsError("failed-precondition", "Feche primeiro a despesa e confira se ela já foi quitada.");
  const destinos = destinosDaDespesa(conta.pagamentos, conta.consumo, uid);
  if (!Object.keys(destinos).length)
    throw new HttpsError("failed-precondition", "Você não tem valor pendente nesta despesa.");
  return destinos;
}

function criarFuncoesQuitacao(fonte) {
  const simularQuitacao = onCall(async ({ auth, data }) => {
    const { id, moeda } = data || {};
    acesso(auth, id);
    if (typeof moeda !== "string" || !/^[A-Z]{3}$/.test(moeda))
      throw new HttpsError("invalid-argument", "Escolha a moeda de pagamento.");
    const ref = getFirestore().collection("despesaContas").doc(id);
    const doc = await ref.get();
    const destinos = pendencias(doc, auth.uid);
    const cupom = JSON.parse(doc.get("cupom"));
    const escalaOrigem = cupom.escala ?? 2;
    const escalaDestino = new Intl.NumberFormat("en", { style: "currency", currency: moeda }).resolvedOptions().maximumFractionDigits;
    const saldo = Object.values(destinos).reduce((soma, valor) => soma + valor, 0);
    const consulta = { origem: cupom.moeda, escalaOrigem, moeda, escalaDestino, saldo, destinos,
      fonte: moeda === cupom.moeda ? "mesma_moeda" : "Frankfurter", taxa: null,
      dataCotacao: null, consultadoEm: new Date().toISOString(), sugerido: null, motivoManual: null };
    if (moeda === cupom.moeda) {
      consulta.escalaDestino = escalaOrigem;
      consulta.sugerido = saldo;
    } else {
      try {
        const cotacao = await fonte.consultar(cupom.moeda, moeda);
        if (cotacao) {
          consulta.sugerido = escalar(saldo, escalaOrigem, escalaDestino, cotacao.taxa);
          Object.assign(consulta, cotacao);
        } else consulta.motivoManual = "moeda_sem_cotacao";
      } catch {
        consulta.motivoManual = "consulta_indisponivel";
      }
    }
    const sim = ref.collection("simulacoesQuitacao").doc();
    await sim.create({ ...consulta, uid: auth.uid });
    return { ...consulta, simulacao: sim.id };
  });

  const confirmarQuitacao = onCall(async ({ auth, data }) => {
    const { id, simulacao, pago } = data || {};
    acesso(auth, id);
    if (typeof simulacao !== "string" || !/^[\w-]{1,128}$/.test(simulacao) ||
        !Number.isSafeInteger(pago) || pago <= 0)
      throw new HttpsError("invalid-argument", "Informe um valor pago positivo.");
    const db = getFirestore();
    const ref = db.collection("despesaContas").doc(id);
    const sim = ref.collection("simulacoesQuitacao").doc(simulacao);
    await db.runTransaction(async tx => {
      const [doc, simDoc] = await Promise.all([tx.get(ref), tx.get(sim)]);
      const anterior = doc.exists ? doc.get("quitacoes")?.[auth.uid] : null;
      if (anterior?.simulacao === simulacao && anterior.pago === pago) return;
      const destinos = pendencias(doc, auth.uid);
      const consulta = simDoc.data();
      if (!consulta || consulta.uid !== auth.uid || Object.keys(destinos).length !== Object.keys(consulta.destinos).length ||
          Object.entries(destinos).some(([uid, valor]) => consulta.destinos[uid] !== valor))
        throw new HttpsError("failed-precondition", "Simule a quitação novamente.");
      const registro = { ...consulta, simulacao, pago, pagoPorCredor: distribuirPagamento(pago, destinos),
        hora: new Date() };
      const evento = ref.collection("historico").doc();
      const aviso = db.collection("despesaAvisos").doc();
      tx.update(ref, { quitacoes: { ...(doc.get("quitacoes") || {}), [auth.uid]: registro },
        ultimoEvento: evento.id, ultimoAviso: aviso.id });
      tx.create(evento, { autor: auth.uid, detalhe: "Registrou uma quitação", acao: "quitacao", hora: FieldValue.serverTimestamp(),
        mudancas: [{ campo: "Quitação", anterior: null, novo: registro }] });
      tx.create(aviso, { autor: auth.uid, conta: id, evento: evento.id, hora: FieldValue.serverTimestamp() });
      tx.delete(sim);
    });
    return { id };
  });
  return { simularQuitacao, confirmarQuitacao };
}
module.exports = { criarFuncoesQuitacao };
