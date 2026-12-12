package com.vacari.gerupreco.activity.despesas;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;
import java.util.Map;

final class Dinheiro {
    private Dinheiro() {}

    static int escala(String moeda) {
        int casas = Currency.getInstance(moeda).getDefaultFractionDigits();
        if (casas < 0) throw new IllegalArgumentException("Escolha uma moeda com unidade monetária definida.");
        return casas;
    }

    static long emUnidades(BigDecimal valor, int escala) {
        return valor.movePointRight(escala).longValueExact();
    }

    static long totalDoItem(long unitario, int quantidade) {
        return Math.multiplyExact(unitario, quantidade);
    }

    static BigDecimal precoUnitario(long total, int quantidade, int escala) {
        return BigDecimal.valueOf(total, escala).divide(BigDecimal.valueOf(quantidade), escala, RoundingMode.HALF_UP);
    }

    static long converter(long valor, int escalaOrigem, BigDecimal cotacao, int escalaDestino) {
        if (cotacao.signum() <= 0) throw new IllegalArgumentException("Cotação inválida.");
        return emUnidades(BigDecimal.valueOf(valor, escalaOrigem).multiply(cotacao)
                .setScale(escalaDestino, RoundingMode.HALF_UP), escalaDestino);
    }

    static void validarPagadores(long total, Map<String,Long> pagamentos) {
        if (total <= 0 || pagamentos.isEmpty() || pagamentos.values().stream().anyMatch(valor -> valor <= 0))
            throw new IllegalArgumentException("Informe pelo menos um pagador com valor positivo.");
        long soma = pagamentos.values().stream().reduce(0L, Math::addExact);
        if (soma != total) throw new IllegalArgumentException("A soma dos pagamentos deve ser igual ao total.");
    }
}
