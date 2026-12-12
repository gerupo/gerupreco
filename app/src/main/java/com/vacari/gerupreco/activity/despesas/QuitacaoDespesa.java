package com.vacari.gerupreco.activity.despesas;

import com.vacari.gerupreco.R;

import android.widget.EditText;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.*;

final class QuitacaoDespesa {
    private final DespesasActivity tela;
    private final String id;
    private final ContasRepository.Estado estado;

    QuitacaoDespesa(DespesasActivity tela, String id, ContasRepository.Estado estado) {
        this.tela = tela;
        this.id = id;
        this.estado = estado;
    }

    void abrir() {
        SeletoresDespesa.moeda(tela, moeda -> simular(moeda.getCurrencyCode()));
    }

    private void simular(String moeda) {
        var barra = new android.widget.ProgressBar(tela);
        barra.setContentDescription(tela.getString(R.string.despesas_quitacao_consultando));
        var campos = tela.camposDialogo();
        campos.addView(barra);
        var progresso = new MaterialAlertDialogBuilder(tela).setMessage(tela.getString(R.string.despesas_quitacao_consultando))
                .setView(campos).setNegativeButton(tela.getString(R.string.despesas_cancelar), null).show();
        tela.repo.acionar("simularQuitacao", Map.of("id", id, "moeda", moeda))
                .addOnSuccessListener(tela, resultado -> {
                    if (!progresso.isShowing()) return;
                    progresso.dismiss();
                    if (resultado.getData() instanceof Map<?,?> dados) confirmar(dados);
                }).addOnFailureListener(tela, e -> {
                    if (progresso.isShowing()) { progresso.dismiss(); tela.erro(e); }
                });
    }

    private void confirmar(Map<?,?> dados) {
        var moeda = new Conta();
        moeda.moeda = (String) dados.get("moeda");
        moeda.escala = ((Number) dados.get("escalaDestino")).intValue();
        var campos = tela.camposDialogo();
        EditText valor = tela.campo(campos, tela.getString(R.string.despesas_valor_pago_entrada), "");
        Number sugerido = (Number) dados.get("sugerido");
        ValorDespesa.configurar(valor, sugerido == null ? 0 : sugerido.longValue(), sugerido == null, false, moeda);
        var dialogo = new MaterialAlertDialogBuilder(tela).setTitle(tela.getString(R.string.despesas_quitacao_titulo))
                .setMessage(resumo(dados)).setView(campos).setNegativeButton(tela.getString(R.string.despesas_cancelar), null)
                .setPositiveButton(tela.getString(R.string.despesas_confirmar_pagamento), null).show();
        var salvar = dialogo.getButton(AlertDialog.BUTTON_POSITIVE);
        salvar.setOnClickListener(v -> {
            long pago;
            try {
                pago = ValorDespesa.ler(valor, moeda.moeda, moeda.escala());
                if (pago <= 0) throw new IllegalArgumentException();
            } catch (RuntimeException e) {
                valor.setError(tela.getString(R.string.despesas_valor_pago_invalido));
                valor.requestFocus();
                return;
            }
            tela.enviarDialogo(dialogo, campos, () -> tela.repo.acionar("confirmarQuitacao",
                    Map.of("id", id, "simulacao", dados.get("simulacao"), "pago", pago)));
        });
    }

    String resumo(Map<?,?> dados) {
        String origem = (String) dados.get("origem");
        String moeda = (String) dados.get("moeda");
        int escalaOrigem = ((Number) dados.get("escalaOrigem")).intValue();
        int escalaDestino = ((Number) dados.get("escalaDestino")).intValue();
        StringBuilder texto = new StringBuilder(tela.getString(R.string.despesas_saldo_original, ValorDespesa.exibir(
                ((Number) dados.get("saldo")).longValue(), origem, escalaOrigem)));
        if (dados.get("taxa") != null) {
            texto.append("\n").append(tela.getString(R.string.despesas_cotacao, origem, dados.get("taxa"), moeda, dados.get("dataCotacao")))
                    .append("\n").append(tela.getString(R.string.despesas_consulta, dados.get("consultadoEm")));
        } else if (dados.get("motivoManual") != null) {
            texto.append("\n").append(tela.getString(R.string.despesas_valor_manual,
                    tela.getString("moeda_sem_cotacao".equals(dados.get("motivoManual"))
                            ? R.string.despesas_sem_cotacao : R.string.despesas_cotacao_indisponivel)));
        }
        if (dados.get("sugerido") instanceof Number sugerido)
            texto.append("\n").append(tela.getString(R.string.despesas_valor_sugerido, ValorDespesa.exibir(sugerido.longValue(), moeda, escalaDestino)));
        if (dados.get("pago") instanceof Number pago)
            texto.append("\n").append(tela.getString(R.string.despesas_valor_pago, ValorDespesa.exibir(pago.longValue(), moeda, escalaDestino)));
        boolean confirmado = dados.get("pagoPorCredor") instanceof Map<?,?>;
        if (dados.get(confirmado ? "pagoPorCredor" : "destinos") instanceof Map<?,?> destinos) {
            destinos.forEach((uid, valor) -> texto.append("\n").append(estado.nomes.get(uid)).append(" · ")
                    .append(ValorDespesa.exibir(((Number) valor).longValue(), confirmado ? moeda : origem,
                            confirmado ? escalaDestino : escalaOrigem)));
        }
        return texto.toString();
    }
}
