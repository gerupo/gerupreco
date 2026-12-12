package com.vacari.gerupreco.activity.despesas;

import com.vacari.gerupreco.R;

import android.widget.EditText;
import androidx.appcompat.app.AlertDialog;
import com.google.firebase.firestore.Query;
import java.util.*;

final class DetalheConta {
    private final DespesasActivity tela;
    private final ContasRepository.Estado estado;
    private final String id, uid;
    private final boolean responsavel;
    DetalheConta(DespesasActivity tela, String id, ContasRepository.Estado estado) {
        this.tela = tela; this.id = id; this.estado = estado; uid = tela.uid();
        responsavel = uid.equals(estado.autor);
    }
    private String dinheiro(long valor) {
        return estado.conta.formatarValor(valor);
    }
    void mostrar() {
        Conta conta = estado.conta;
        tela.setTitle(conta.restaurante);
        tela.secao(dinheiro(conta.total)).setTextAppearance(com.vacari.gerupreco.R.style.TextAppearance_GeruPreco_HeadlineLg);
        tela.texto(tela.getString(R.string.despesas_data_status, tela.dataExibida(conta.data),
                tela.getString(estado.fechada ? R.string.despesas_fechada : R.string.despesas_em_marcacao)));
        tela.texto(tela.getString(R.string.despesas_conta_responsavel, estado.nomes.get(estado.autor)));
        if (estado.cupomImagem != null && estado.participantes.contains(uid))
            tela.secundaria(tela.getString(R.string.despesas_ver_cupom), () -> ImagemCupom.mostrar(tela, estado.cupomImagem));
        if (conta.partes != null) {
            tela.secao(tela.getString(R.string.despesas_divisao_partes));
            conta.consumo(estado.escolhas).forEach((p, parte) -> tela.texto(
                    estado.nomes.get(p) + " · " + conta.partes.get(p) + " · " + dinheiro(parte)));
        } else if (!estado.fechada && estado.participantes.contains(uid)) {
            if (responsavel) tela.contorno(tela.getString(R.string.despesas_editar_consumo), this::consumo);
            else tela.primaria(tela.getString(R.string.despesas_editar_consumo), this::consumo);
        }
        if (conta.partes == null) {
            tela.secao(tela.getString(R.string.despesas_confirmacao_consumo));
            estado.participantes.forEach(p -> {
                boolean concluido = Boolean.TRUE.equals(estado.confirmacoes.get(p));
                tela.texto(estado.nomes.get(p) + " · " + tela.getString(concluido ? R.string.despesas_concluido : R.string.despesas_pendente))
                        .setTextColor(tela.getColor(concluido ? R.color.despesas_sucesso : R.color.despesas_aviso));
            });
        }
        for (int i = 0; i < conta.itens.size(); i++) {
            Conta.Item item = conta.itens.get(i);
            int atribuidas = 0;
            for (int unidade = 0; unidade < item.quantidade; unidade++)
                if (!Conta.pesos(estado.escolhas, item.chave(i, unidade)).isEmpty()) atribuidas++;
            int faltantes = item.quantidade - atribuidas;
            tela.secao(item.nome);
            String atribuicao = tela.getString(R.string.despesas_atribuicao, atribuidas, item.quantidade);
            if (faltantes > 0) atribuicao += " · " + tela.getResources().getQuantityString(R.plurals.despesas_unidades_pendentes, faltantes, faltantes);
            tela.texto(atribuicao).setTextColor(tela.getColor(faltantes > 0 ? R.color.despesas_aviso : R.color.despesas_sucesso));
            for (int j = 0; j < item.quantidade; j++) {
                String chave = item.chave(i,j);
                String unidade = item.nome + (item.quantidade > 1 ? " (" + (j+1) + "/" + item.quantidade + ")" : "");
                long valor = item.valor(j);
                Map<String,Long> pesos = Conta.pesos(estado.escolhas, chave);
                List<String> partes = new ArrayList<>();
                if (!pesos.isEmpty()) Conta.repartir(valor, pesos).forEach((p, v) ->
                        partes.add(estado.nomes.get(p) + " · " + dinheiro(v) + " (" +
                                tela.getResources().getQuantityString(R.plurals.despesas_partes_peso,
                                        pesos.get(p) == 1 ? 1 : 2, pesos.get(p)) + ")"));
                String rotulo = unidade + " · " + dinheiro(valor) + "\n" + (partes.isEmpty() ? tela.getString(R.string.despesas_disponivel) : String.join("\n", partes));
                if (estado.fechada) tela.texto(rotulo);
                else tela.linha(unidade + " · " + dinheiro(valor), partes.isEmpty() ? tela.getString(R.string.despesas_marcar_consumo) : String.join("\n", partes), () -> {
                    if (responsavel) escolherPessoa(tela.getString(R.string.despesas_consumo_de_quem), estado.participantes, p -> marcar(p, chave, unidade, pesos));
                    else marcar(uid, chave, unidade, pesos);
                });
            }
        }
        if (conta.ajuste != 0) {
            tela.texto((estado.ajustes.isEmpty() ? tela.getString(R.string.despesas_ajuste_proporcional) : tela.getString(R.string.despesas_ajuste_por_pessoa)) + " · " + dinheiro(conta.ajuste));
            estado.ajustes.forEach((p, v) -> tela.texto(estado.nomes.get(p) + " · " + dinheiro(v)));
            if (responsavel && !estado.fechada) tela.secundaria(tela.getString(R.string.despesas_editar_ajuste), this::ajuste);
        }
        tela.secao(tela.getString(R.string.despesas_pagadores));
        estado.pagamentos.forEach((p, v) -> { if (v > 0) tela.texto(estado.nomes.get(p) + " · " + dinheiro(v)); });
        if (responsavel && !estado.fechada && !estado.pagamentosValidados) tela.contorno(tela.getString(R.string.despesas_informar_pagamento),
                () -> escolherPessoa(tela.getString(R.string.despesas_quem_adiantou), estado.nomes.keySet(), this::pagamento));
        try {
            var consumo = conta.consumo(estado.escolhas, estado.ajustes);
            tela.secao(estado.fechada ? tela.getString(R.string.despesas_saldo_lancamento) : tela.getString(R.string.despesas_saldo_previa));
            estado.nomes.forEach((p, nome) -> {
                long parte = consumo.getOrDefault(p, 0L);
                long pago = estado.pagamentos.getOrDefault(p, 0L);
                long saldo = pago - parte;
                boolean quitado = estado.quitacoes.containsKey(p);
                String situacao = quitado ? tela.getString(R.string.despesas_quitado) :
                        saldo == 0 ? tela.getString(R.string.despesas_em_dia) :
                        tela.getString(saldo > 0 ? R.string.despesas_recebe : R.string.despesas_deve, dinheiro(Math.abs(saldo)));
                var linha = tela.texto(tela.getString(R.string.despesas_saldo_pessoa, nome, dinheiro(parte), dinheiro(pago), situacao));
                linha.setFontFeatureSettings("tnum");
                linha.setTextColor(tela.getColor(quitado || saldo > 0 ? R.color.despesas_sucesso :
                        saldo < 0 ? R.color.despesas_erro : R.color.on_surface_variant));
            });
        } catch (IllegalArgumentException e) { tela.texto(e.getMessage()); }
        if (responsavel && !estado.fechada) tela.primaria(tela.getString(R.string.despesas_fechar_lancamento), () ->
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(tela).setMessage(tela.getString(R.string.despesas_confirmar_fechamento))
                        .setPositiveButton(tela.getString(R.string.despesas_fechar), (d,i) -> tela.executarAcao(() -> tela.repo.fechar(id, uid, estado)))
                        .setNegativeButton(tela.getString(R.string.despesas_revisar), null).show());
        if (estado.fechada) {
            QuitacaoDespesa quitacao = new QuitacaoDespesa(tela, id, estado);
            estado.quitacoes.forEach((p, registro) -> tela.texto(estado.nomes.get(p) + " · " + quitacao.resumo(registro)));
            if (estado.consumo.getOrDefault(uid, 0L) > estado.pagamentos.getOrDefault(uid, 0L)
                    && !estado.quitacoes.containsKey(uid)) tela.primaria(tela.getString(R.string.despesas_marcar_paga), quitacao::abrir);
        }
        tela.secundaria(tela.getString(R.string.despesas_ver_historico), this::historico);
    }

    private void consumo() {
        var campos = tela.camposDialogo();
        Map<String,Long> anterior = estado.escolhas.getOrDefault(uid, Map.of());
        Map<String,EditText> entradas = new LinkedHashMap<>();
        for (int linha = 0; linha < estado.conta.itens.size(); linha++) {
            Conta.Item item = estado.conta.itens.get(linha);
            for (int unidade = 0; unidade < item.quantidade; unidade++) {
                String chave = item.chave(linha, unidade);
                String label = item.nome + (item.quantidade > 1 ? " (" + (unidade + 1) + "/" + item.quantidade + ")" : "");
                var campo = tela.campo(campos, label, Long.toString(anterior.getOrDefault(chave, 0L)));
                campo.setRawInputType(android.text.InputType.TYPE_CLASS_NUMBER);
                entradas.put(chave, campo);
            }
        }
        var scroll = new android.widget.ScrollView(tela);
        scroll.addView(campos);
        var dialogo = new com.google.android.material.dialog.MaterialAlertDialogBuilder(tela)
                .setTitle(tela.getString(R.string.despesas_minhas_partes)).setView(scroll)
                .setNegativeButton(tela.getString(R.string.despesas_cancelar), null).setPositiveButton(tela.getString(R.string.despesas_salvar), null).show();
        var salvar = dialogo.getButton(AlertDialog.BUTTON_POSITIVE);
        salvar.setOnClickListener(v -> {
            Map<String,Long> novas = new HashMap<>();
            for (var entrada : entradas.entrySet()) {
                var campo = entrada.getValue();
                try {
                    String texto = campo.getText().toString();
                    long peso = texto.isBlank() ? 0 : Long.parseLong(texto);
                    if (peso < 0) throw new NumberFormatException();
                    if (peso > 0) novas.put(entrada.getKey(), peso);
                } catch (NumberFormatException e) {
                    campo.setError(tela.getString(R.string.despesas_partes_invalidas));
                    campo.requestFocus();
                    return;
                }
            }
            tela.enviarDialogo(dialogo, campos, () -> tela.repo.marcarMeuConsumo(id, uid, novas, anterior));
        });
    }

    private void escolherPessoa(String titulo, Collection<String> pessoas, java.util.function.Consumer<String> acao) {
        var ids = new ArrayList<>(pessoas);
        ids.sort(Comparator.comparing(estado.nomes::get));
        String[] nomes = ids.stream().map(estado.nomes::get).toArray(String[]::new);
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(tela).setTitle(titulo).setItems(nomes, (d,i) -> acao.accept(ids.get(i))).show();
    }

    private void marcar(String pessoa, String chave, String descricao, Map<String,Long> pesos) {
        var campos = tela.camposDialogo();
        EditText partes = tela.campo(campos, tela.getString(R.string.despesas_partes),
                Long.toString(pesos.getOrDefault(pessoa, 1L)));
        partes.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        int titulo = pesos.keySet().stream().anyMatch(p -> !p.equals(pessoa))
                ? R.string.despesas_compartilhar_unidade : R.string.despesas_marcar_unidade;
        var dialogo = new com.google.android.material.dialog.MaterialAlertDialogBuilder(tela).setTitle(titulo)
                .setMessage(tela.getString(R.string.despesas_partes_de, descricao, estado.nomes.get(pessoa)))
                .setView(campos).setPositiveButton(R.string.despesas_confirmar, null)
                .setNeutralButton(R.string.despesas_desmarcar, null)
                .setNegativeButton(R.string.despesas_cancelar, null).show();
        var desmarcar = dialogo.getButton(AlertDialog.BUTTON_NEUTRAL);
        dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            long peso;
            try {
                peso = Long.parseLong(partes.getText().toString());
                if (peso < 0) throw new NumberFormatException();
            } catch (NumberFormatException e) {
                partes.setError(tela.getString(R.string.despesas_partes_invalidas));
                partes.requestFocus();
                return;
            }
            tela.enviarDialogo(dialogo, campos, () -> tela.repo.marcar(id, uid, pessoa, chave, peso, pesos, descricao));
        });
        desmarcar.setOnClickListener(v ->
                tela.enviarDialogo(dialogo, campos, () -> tela.repo.marcar(id, uid, pessoa, chave, 0, pesos, descricao)));
    }
    private void pagamento(String pessoa) {
        var campos = tela.camposDialogo();
        EditText valor = tela.campo(campos, estado.conta.moeda, "");
        ValorDespesa.configurar(valor, estado.pagamentos.getOrDefault(pessoa, 0L), false, false, estado.conta);
        var dialogo = new com.google.android.material.dialog.MaterialAlertDialogBuilder(tela)
                .setTitle(tela.getString(R.string.despesas_adiantamento_de, estado.nomes.get(pessoa)))
                .setView(campos).setPositiveButton(R.string.despesas_salvar, null)
                .setNegativeButton(R.string.despesas_cancelar,null).show();
        dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            long pago;
            try {
                pago = ValorDespesa.ler(valor, estado.conta.moeda, estado.conta.escala());
                if (pago < 0 || pago > estado.conta.total) throw new IllegalArgumentException();
            } catch (RuntimeException e) {
                valor.setError(tela.getString(R.string.despesas_adiantamento_invalido));
                valor.requestFocus();
                return;
            }
            tela.enviarDialogo(dialogo, campos, () -> tela.repo.pagamento(id, uid, pessoa, pago));
        });
    }
    private void ajuste() {
        android.widget.LinearLayout linhas = tela.camposDialogo();
        linhas.setOrientation(android.widget.LinearLayout.VERTICAL);
        Map<String,EditText> campos = new LinkedHashMap<>();
        estado.nomes.forEach((p, nome) -> {
            EditText valor = tela.campo(linhas, nome, "");
            ValorDespesa.configurar(valor, estado.ajustes.getOrDefault(p, 0L), false, true, estado.conta);
            campos.put(p, valor);
        });
        android.widget.ScrollView scroll = new android.widget.ScrollView(tela); scroll.addView(linhas);
        AlertDialog dialog = new com.google.android.material.dialog.MaterialAlertDialogBuilder(tela).setTitle(tela.getString(R.string.despesas_distribuir_ajuste, dinheiro(estado.conta.ajuste)))
                .setView(scroll).setPositiveButton(tela.getString(R.string.despesas_salvar), null)
                .setNeutralButton(R.string.despesas_usar_proporcional, null)
                .setNegativeButton(tela.getString(R.string.despesas_cancelar), null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v ->
                tela.enviarDialogo(dialog, linhas, () -> salvarAjuste(Map.of())));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            Map<String,Long> valores = new TreeMap<>();
            long soma = 0;
            for (var entrada : campos.entrySet()) {
                EditText campo = entrada.getValue();
                try {
                    long valor = ValorDespesa.ler(campo, estado.conta.moeda, estado.conta.escala());
                    soma = Math.addExact(soma, valor);
                    valores.put(entrada.getKey(), valor);
                } catch (RuntimeException e) {
                    campo.setError(tela.getString(R.string.despesas_valor_invalido));
                    campo.requestFocus();
                    return;
                }
            }
            if (soma != estado.conta.ajuste) {
                EditText primeiro = campos.values().iterator().next();
                primeiro.setError(tela.getString(R.string.despesas_ajuste_distribuir_total));
                primeiro.requestFocus();
                return;
            }
            tela.enviarDialogo(dialog, linhas, () -> salvarAjuste(valores));
        });
    }

    private com.google.android.gms.tasks.Task<Void> salvarAjuste(Map<String,Long> valores) {
        return tela.repo.alterar(id, uid, (tx, ref, atual) -> {
            tx.update(ref, "ajustes", valores);
            var pessoas = new TreeSet<>(atual.ajustes.keySet());
            pessoas.addAll(valores.keySet());
            var mudancas = pessoas.stream().map(p -> new ContasRepository.Mudanca(atual.nomes.get(p),
                    atual.ajustes.containsKey(p) ? dinheiro(atual.ajustes.get(p)) : tela.getString(R.string.despesas_proporcional),
                    valores.containsKey(p) ? dinheiro(valores.get(p)) : tela.getString(R.string.despesas_proporcional)))
                    .collect(java.util.stream.Collectors.toList());
            return new ContasRepository.Evento(tela.getString(R.string.despesas_ajuste_atualizado), "ajuste", mudancas);
        });
    }
    private void historico() {
        var carregamento = new com.google.android.material.dialog.MaterialAlertDialogBuilder(tela)
                .setTitle(R.string.despesas_historico).setView(new android.widget.ProgressBar(tela))
                .setNegativeButton(R.string.despesas_cancelar, null).show();
        tela.repo.contas.document(id).collection("historico").orderBy("hora", Query.Direction.ASCENDING).get()
                .addOnSuccessListener(tela, docs -> {
                    if (!carregamento.isShowing()) return;
                    carregamento.dismiss();
                    var conteudo = tela.camposDialogo();
                    for (var doc : docs) {
                        var hora = doc.getDate("hora");
                        var autor = estado.nomes.getOrDefault(doc.getString("autor"), tela.getString(R.string.despesas_participante));
                        var cabecalho = new android.widget.TextView(tela);
                        cabecalho.setTextAppearance(com.vacari.gerupreco.R.style.TextAppearance_GeruPreco_TitleMd);
                        cabecalho.setText(autor + " · " + doc.getString("detalhe"));
                        conteudo.addView(cabecalho);
                        var detalhes = new android.widget.TextView(tela);
                        detalhes.setTextAppearance(com.vacari.gerupreco.R.style.TextAppearance_GeruPreco_BodySm);
                        StringBuilder texto = new StringBuilder(hora == null ? "" : java.text.DateFormat.getDateTimeInstance().format(hora));
                        if (doc.get("mudancas") instanceof List<?> mudancas) for (Object entrada : mudancas) {
                            if (!(entrada instanceof Map<?,?> mudanca)) continue;
                            if (mudanca.get("novo") instanceof Map<?,?> quito) {
                                texto.append("\n").append(new QuitacaoDespesa(tela, id, estado).resumo(quito));
                            } else {
                                texto.append("\n").append(mudanca.get("campo")).append(" · ")
                                        .append(Objects.toString(mudanca.get("anterior"), "—")).append(" → ")
                                        .append(Objects.toString(mudanca.get("novo"), "—"));
                            }
                        }
                        detalhes.setText(texto.append("\n"));
                        conteudo.addView(detalhes);
                    }
                    var scroll = new android.widget.ScrollView(tela);
                    scroll.addView(conteudo);
                    new com.google.android.material.dialog.MaterialAlertDialogBuilder(tela).setTitle(tela.getString(R.string.despesas_historico))
                            .setView(scroll).setPositiveButton(tela.getString(R.string.despesas_voltar),null).show();
                }).addOnFailureListener(tela, e -> {
                    if (!carregamento.isShowing()) return;
                    carregamento.dismiss();
                    new com.google.android.material.dialog.MaterialAlertDialogBuilder(tela)
                            .setMessage(R.string.despesas_erro_leitura)
                            .setPositiveButton(R.string.despesas_repetir, (d,i) -> historico())
                            .setNegativeButton(R.string.despesas_cancelar, null).show();
                });
    }
}
