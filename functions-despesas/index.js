"use strict";

const { createHash } = require("node:crypto");
const { initializeApp } = require("firebase-admin/app");
const { getStorage } = require("firebase-admin/storage");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { validar } = require("./validar");

initializeApp();

exports.abrirDespesa = onCall(async ({ auth, data }) => {
  if (auth?.token.firebase?.sign_in_provider !== "google.com")
    throw new HttpsError("unauthenticated", "Entre com sua conta Google.");
  let conta;
  try {
    conta = validar(data);
  } catch (erro) {
    throw new HttpsError("invalid-argument", erro instanceof SyntaxError || erro instanceof RangeError
      ? "Confira os dados da despesa." : erro.message);
  }
  const db = getFirestore();
  const { id, grupo, cupom, participantes, pagamentos, cupomImagem } = data;
  const autor = auth.uid;
  const pedido = createHash("sha256").update(JSON.stringify([
    grupo, cupom, [...participantes].sort(), Object.entries(pagamentos).sort(), cupomImagem ?? null,
  ])).digest("hex");
  if (cupomImagem != null && (typeof cupomImagem !== "string" ||
      !cupomImagem.startsWith(`cupons/${autor}/${id}/`) ||
      !/^anexo-[0-9]+[.]jpg$/.test(cupomImagem.split("/").slice(3).join("/"))))
    throw new HttpsError("invalid-argument", "Confira o anexo do cupom.");
  const ref = db.collection("despesaContas").doc(id);
  const grupoRef = db.collection("despesaGrupos").doc(grupo);
  const evento = ref.collection("historico").doc("abertura");
  const aviso = db.collection("despesaAvisos").doc(id);
  await db.runTransaction(async tx => {
    const [existente, grupoDoc] = await Promise.all([tx.get(ref), tx.get(grupoRef)]);
    const dadosGrupo = grupoDoc.data();
    const membros = dadosGrupo?.membros || [];
    const pagadores = Object.keys(pagamentos);
    if (![autor, ...participantes, ...pagadores].every(uid => membros.includes(uid)) ||
        pagadores.some(uid => uid !== autor && !participantes.includes(uid)))
      throw new HttpsError("permission-denied", "Confira as pessoas e os pagadores do grupo.");
    if (existente.exists) {
      if (existente.get("autor") === autor && existente.get("pedidoAbertura") === pedido) return;
      throw new HttpsError("already-exists", "Já existe uma despesa com esse identificador.");
    }
    if (cupomImagem) {
      try {
        const arquivo = getStorage().bucket().file(cupomImagem);
        const [metadados] = await arquivo.getMetadata();
        if (metadados.contentType !== "image/jpeg" || Number(metadados.size) > 4 * 1024 * 1024)
          throw new Error("Formato inválido");
        if (metadados.metadata?.firebaseStorageDownloadTokens)
          await arquivo.setMetadata({ metadata: { firebaseStorageDownloadTokens: null } });
      } catch {
        throw new HttpsError("failed-precondition", "O cupom ainda não foi enviado. Tente salvar novamente.");
      }
    }
    const nomes = Object.fromEntries([...new Set([autor, ...participantes])].map(uid => [uid, dadosGrupo.nomes[uid]]));
    tx.create(ref, { versao: 2, grupo, autor, participantes, nomes, cupom, total: conta.total, pedidoAbertura: pedido,
      escolhas: {}, pagamentos, ...(cupomImagem ? { cupomImagem } : {}), fechada: false, ultimoAviso: aviso.id, ultimoEvento: evento.id });
    tx.create(evento, { autor, detalhe: "Criou a despesa", acao: "abertura", hora: FieldValue.serverTimestamp(),
      mudancas: [{ campo: "Nome", anterior: null, novo: conta.restaurante },
        { campo: "Total em unidades monetárias", anterior: null, novo: conta.total }] });
    tx.create(grupoRef.collection("resumos").doc(id), { autor, nome: conta.restaurante, data: conta.data });
    tx.create(aviso, { conta: id, autor, evento: evento.id, hora: FieldValue.serverTimestamp() });
  });
  return { id };
});

Object.assign(exports, require("./registrarQuitacao").criarFuncoesQuitacao(require("./frankfurter")));
