package com.vacari.gerupreco.activity.despesas;

import com.google.android.gms.tasks.Task;
import com.google.firebase.firestore.*;
import com.google.gson.Gson;
import java.util.*;

final class ContasRepository {
    final FirebaseFirestore db = FirebaseFirestore.getInstance();
    final CollectionReference pessoas = db.collection("despesaPessoas");
    final CollectionReference grupos = db.collection("despesaGrupos");
    final CollectionReference contas = db.collection("despesaContas");
    static final Gson JSON = new Gson();

    Task<Void> identificar(String uid, String nome, String aparelho) {
        WriteBatch batch = db.batch();
        batch.set(pessoas.document(uid), Map.of("nome", nome));
        if (!"aparelho-sem-id".equals(aparelho))
            batch.set(db.collection("despesaAparelhos").document(aparelho), Map.of("uid", uid), SetOptions.merge());
        return batch.commit();
    }

    Task<Void> abrir(String id, String grupo, Conta conta, Set<String> participantes, Map<String,Long> pagamentos, String anexo) {
        conta.validar();
        Dinheiro.validarPagadores(conta.total, pagamentos);
        Map<String,Object> pedido = new HashMap<>(Map.of("id", id, "grupo", grupo, "cupom", JSON.toJson(conta),
                "participantes", new ArrayList<>(participantes), "pagamentos", pagamentos));
        if (anexo != null) pedido.put("cupomImagem", anexo);
        return acionar("abrirDespesa", pedido).onSuccessTask(ignorado -> com.google.android.gms.tasks.Tasks.forResult(null));
    }

    private DocumentReference novoAviso() { return db.collection("despesaAvisos").document(); }

    static final class Estado {
        final Conta conta;
        final String autor, cupomImagem;
        final List<String> participantes;
        final boolean fechada, pagamentosValidados;
        final Map<String,String> nomes;
        final Map<String,Map<String,Long>> escolhas;
        final Map<String,Long> pagamentos, ajustes, consumo;
        final Map<String,Boolean> confirmacoes;
        final Map<String,Map<String,Object>> quitacoes;
        @SuppressWarnings("unchecked")
        Estado(DocumentSnapshot doc) {
            conta = JSON.fromJson(doc.getString("cupom"), Conta.class);
            autor = doc.getString("autor");
            cupomImagem = doc.getString("cupomImagem");
            participantes = (List<String>) doc.get("participantes");
            pagamentosValidados = Long.valueOf(2).equals(doc.getLong("versao"));
            fechada = Boolean.TRUE.equals(doc.getBoolean("fechada"));
            nomes = (Map<String,String>) doc.get("nomes");
            escolhas = (Map<String,Map<String,Long>>) doc.get("escolhas");
            consumo = doc.contains("consumo") ? (Map<String,Long>) doc.get("consumo") : Map.of();
            confirmacoes = doc.contains("confirmacoes") ? (Map<String,Boolean>) doc.get("confirmacoes") : Map.of();
            quitacoes = doc.contains("quitacoes") ? (Map<String,Map<String,Object>>) doc.get("quitacoes") : Map.of();
            pagamentos = (Map<String,Long>) doc.get("pagamentos");
            ajustes = doc.contains("ajustes") ? (Map<String,Long>) doc.get("ajustes") : Map.of();
        }
    }

    record Mudanca(String campo, Object anterior, Object novo) {
        Map<String,Object> dados() {
            Map<String,Object> dados = new LinkedHashMap<>();
            dados.put("campo", campo);
            dados.put("anterior", anterior);
            dados.put("novo", novo);
            return dados;
        }
    }

    record Evento(String detalhe, String acao, List<Mudanca> mudancas) {}
    interface Alteracao { Evento aplicar(Transaction tx, DocumentReference ref, Estado estado); }

    Task<com.google.firebase.functions.HttpsCallableResult> acionar(String funcao, Map<String,Object> dados) {
        return com.google.firebase.functions.FirebaseFunctions.getInstance().getHttpsCallable(funcao).call(dados);
    }

    Task<Void> alterar(String id, String uid, Alteracao alteracao) {
        DocumentReference ref = contas.document(id);
        DocumentReference evento = ref.collection("historico").document();
        DocumentReference aviso = novoAviso();
        return db.runTransaction(tx -> {
            Estado estado = new Estado(tx.get(ref));
            if (estado.fechada) throw new IllegalArgumentException("Esta conta já foi fechada.");
            Evento alterado = alteracao.aplicar(tx, ref, estado);
            tx.set(evento, Map.of("autor", uid, "detalhe", alterado.detalhe(), "acao", alterado.acao(),
                    "mudancas", alterado.mudancas().stream().map(Mudanca::dados).collect(java.util.stream.Collectors.toList()),
                    "hora", FieldValue.serverTimestamp()));
            tx.update(ref, Map.of("ultimoAviso", aviso.getId(), "ultimoEvento", evento.getId()));
            tx.set(aviso, Map.of("conta", id, "autor", uid, "evento", evento.getId(), "hora", FieldValue.serverTimestamp()));
            return null;
        });
    }

    Task<Void> marcar(String id, String uid, String pessoa, String chave, long peso,
                      Map<String,Long> vistos, String descricao) {
        return alterar(id, uid, (tx, ref, estado) -> {
            if (!Conta.pesos(estado.escolhas, chave).equals(vistos))
                throw new IllegalArgumentException("A marcação mudou. Confira quem já marcou e tente de novo.");
            Map<String,Long> linhas = new HashMap<>(estado.escolhas.getOrDefault(pessoa, Map.of()));
            if (peso == 0) linhas.remove(chave); else linhas.put(chave, peso);
            tx.update(ref, FieldPath.of("escolhas", pessoa), linhas);
            if (peso != vistos.getOrDefault(pessoa, 0L))
                tx.update(ref, FieldPath.of("confirmacoes", pessoa), false);
            return new Evento("Alterou o consumo de " + estado.nomes.get(pessoa), "consumo",
                    List.of(new Mudanca(descricao, vistos.getOrDefault(pessoa, 0L), peso)));
        });
    }

    Task<Void> marcarMeuConsumo(String id, String uid, Map<String,Long> novas,
                               Map<String,Long> anteriores) {
        return alterar(id, uid, (tx, ref, estado) -> {
            if (!estado.escolhas.getOrDefault(uid, Map.of()).equals(anteriores))
                throw new IllegalArgumentException("Suas marcações mudaram. Abra o formulário novamente.");
            tx.update(ref, FieldPath.of("escolhas", uid), novas);
            tx.update(ref, FieldPath.of("confirmacoes", uid), true);
            List<Mudanca> mudancas = new ArrayList<>();
            for (int linha = 0; linha < estado.conta.itens.size(); linha++) {
                Conta.Item item = estado.conta.itens.get(linha);
                for (int unidade = 0; unidade < item.quantidade; unidade++) {
                    String chave = item.chave(linha, unidade);
                    long antes = anteriores.getOrDefault(chave, 0L);
                    long depois = novas.getOrDefault(chave, 0L);
                    if (antes != depois) mudancas.add(new Mudanca(item.nome + " (" + (unidade + 1) + ")", antes, depois));
                }
            }
            return new Evento("Salvou suas partes por item", "consumo", mudancas);
        });
    }

    Task<Void> pagamento(String id, String uid, String pessoa, long valor) {
        return alterar(id, uid, (tx, ref, estado) -> {
            tx.update(ref, FieldPath.of("pagamentos", pessoa), valor);
            return new Evento("Atualizou um adiantamento", "pagamento", List.of(new Mudanca(
                    estado.nomes.get(pessoa), estado.conta.formatarValor(estado.pagamentos.getOrDefault(pessoa, 0L)),
                    estado.conta.formatarValor(valor))));
        });
    }

    Task<Void> fechar(String id, String uid, Estado revisado) {
        return alterar(id, uid, (tx, ref, estado) -> {
            if (!estado.escolhas.equals(revisado.escolhas) || !estado.pagamentos.equals(revisado.pagamentos)
                    || !estado.ajustes.equals(revisado.ajustes))
                throw new IllegalArgumentException("A conta mudou. Confira os novos valores antes de fechar.");
            var consumo = estado.conta.consumo(estado.escolhas, estado.ajustes);
            long totalPago = estado.pagamentos.values().stream().reduce(0L, Math::addExact);
            if (totalPago != estado.conta.total)
                throw new IllegalArgumentException("Confira os adiantamentos. Diferença: " + estado.conta.formatarValor(estado.conta.total - totalPago));
            tx.update(ref, Map.of("fechada", true, "consumo", consumo));
            return new Evento("Fechou a despesa", "fechamento", List.of(new Mudanca("Situação", "Em marcação", "Fechada")));
        });
    }
}
