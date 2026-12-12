package com.vacari.gerupreco.activity.despesas;

import java.util.Locale;
import java.util.regex.Pattern;
import java.time.LocalDate;

// Só sugere linhas com preço legível. O original continua visível para conferência.
final class LeituraCupom {
    private static final Pattern LINHA = Pattern.compile("^(.+?)\\s+(?:R\\$\\s*)?([\\d.]+,\\d{2})$");
    private static final Pattern QUANTIDADE = Pattern.compile("^(\\d+)\\s*[xX]\\s*(.+)$");
    private static final Pattern DATA = Pattern.compile("\\b(\\d{2})/(\\d{2})/(\\d{4})\\b");

    static Conta ler(String texto) { return ler(texto, java.util.Set.of(), "BRL"); }

    static Conta ler(String texto, java.util.Set<String> baixaConfianca, String moedaPadrao) {
        Conta conta = new Conta();
        conta.moeda = texto.contains("€") || texto.matches("(?s).*\\bEUR\\b.*") ? "EUR" : texto.contains("R$") ? "BRL" : moedaPadrao;
        for (String codigo : new String[]{"ARS","BRL","CLP","COP","MXN","UYU","USD"}) {
            if (texto.matches("(?s).*\\b" + codigo + "\\b.*")) conta.moeda = codigo;
        }
        conta.escala = Dinheiro.escala(conta.moeda);
        conta.data = LocalDate.now().toString();
        String[] linhas = texto.trim().split("\\R");
        conta.restaurante = linhas[0];
        var data = DATA.matcher(texto);
        if (data.find()) {
            try { conta.data = LocalDate.parse(data.group(3) + "-" + data.group(2) + "-" + data.group(1)).toString(); }
            catch (java.time.DateTimeException ignorada) { }
        }
        for (String linha : linhas) {
            var m = LINHA.matcher(linha.trim());
            if (!m.matches()) continue;
            String nome = m.group(1).trim();
            String categoria = nome.toLowerCase(Locale.ROOT);
            long valor;
            try {
                valor = Dinheiro.emUnidades(new java.math.BigDecimal(m.group(2).replace(".", "").replace(',', '.')), conta.escala());
            } catch (ArithmeticException e) { continue; }
            if (categoria.contains("subtotal") || categoria.contains("sub total")) continue;
            if (categoria.contains("total") || categoria.contains("valor a pagar")) {
                conta.total = valor;
                conta.totalLido = valor;
                conta.moedaLida = conta.moeda;
            } else if (categoria.contains("desconto")) {
                conta.ajuste -= valor;
            } else if (categoria.contains("serviço") || categoria.contains("servico")) {
                conta.ajuste += valor;
            } else if (!categoria.matches(".*(dinheiro|cartão|cartao|crédito|débito|pix|troco|tributo).*")) {
                var q = QUANTIDADE.matcher(nome);
                boolean quantidadeExplicita = q.matches() && q.group(1).length() <= 3;
                Conta.Item item = quantidadeExplicita
                        ? new Conta.Item(q.group(2), Integer.parseInt(q.group(1)), valor)
                        : new Conta.Item(nome, 1, valor);
                item.revisar = !quantidadeExplicita || baixaConfianca.contains(linha.trim());
                conta.itens.add(item);
            }
        }
        return conta;
    }
}
