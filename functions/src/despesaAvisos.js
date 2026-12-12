"use strict";

const { createHash } = require("node:crypto");

async function enviarPendentes(db, messaging, logger) {
  const avisos = await db.collection("despesaAvisos").orderBy("hora").limit(50).get();
  for (const aviso of avisos.docs) {
    try {
      await enviarAviso(db, messaging, aviso);
    } catch (erro) {
      logger.warn(`Aviso de despesa ${aviso.id}: ${erro.code || "falha temporária"}`);
    }
  }
}

async function enviarAviso(db, messaging, aviso) {
  const evento = aviso.data();
  const conta = await db.collection("despesaContas").doc(evento.conta).get();
  const participantes = conta.data()?.participantes;
  if (!participantes || (evento.autor !== conta.get("autor") && !participantes.includes(evento.autor))) {
    await aviso.ref.delete();
    return;
  }

  const envolvidos = [...new Set([...participantes, ...Object.keys(conta.get("pagamentos") || {})])].filter(uid => uid !== evento.autor);
  const registro = evento.evento ? await conta.ref.collection("historico").doc(evento.evento).get() : null;
  const acoes = { abertura: "criou uma despesa", consumo: "atualizou o consumo", pagamento: "atualizou um adiantamento",
    fechamento: "fechou a despesa", ajuste: "ajustou a divisão", quitacao: "registrou uma quitação" };
  const acao = acoes[registro?.get("acao")] || "atualizou uma despesa";
  const autor = conta.get("nomes")?.[evento.autor] || "Um participante";
  const mensagem = `${autor} ${acao}.`;
  const entregues = new Set(evento.entregues || []);
  const destinos = new Set();
  for (let inicio = 0; inicio < envolvidos.length; inicio += 30) {
    const pessoas = envolvidos.slice(inicio, inicio + 30);
    const dispositivos = await db.collection("despesaAparelhos").where("uid", "in", pessoas).get();
    for (const dispositivo of dispositivos.docs) {
      const { token } = dispositivo.data();
      if (token) destinos.add(token);
    }
  }
  let repetir = false;
  for (const token of destinos) {
    const hash = createHash("sha256").update(token).digest("hex");
    if (entregues.has(hash)) continue;
    try {
      await messaging.send({
        token,
        notification: { title: "GeruSplit", body: mensagem },
        data: { tipo: "despesa", evento: aviso.id, despesa: evento.conta, body: mensagem },
        android: { notification: { channelId: "gerusplit_despesas", tag: aviso.id } },
      });
      entregues.add(hash);
    } catch (erro) {
      if (!["messaging/registration-token-not-registered", "messaging/invalid-registration-token"].includes(erro.code))
        repetir = true;
    }
  }
  if (repetir) {
    await aviso.ref.update({ entregues: [...entregues], hora: new Date() });
  } else {
    await aviso.ref.delete();
  }
}

function iniciarAvisos(db, messaging, logger) {
  let ocupado = false;
  async function rodada() {
    if (ocupado) return;
    ocupado = true;
    try {
      await enviarPendentes(db, messaging, logger);
    } catch (erro) {
      logger.warn(`Fila de despesas: ${erro.code || "falha temporária"}`);
    } finally {
      ocupado = false;
    }
  }
  void rodada();
  return setInterval(rodada, 30_000);
}

module.exports = { iniciarAvisos, enviarAviso };
