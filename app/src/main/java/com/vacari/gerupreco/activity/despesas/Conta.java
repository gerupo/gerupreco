package com.vacari.gerupreco.activity.despesas;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public final class Conta {
    public static class Item {
        public String nome;
        public int quantidade;
        public long total;
        public Long precoUnitario;
        public boolean revisar;
        public Item() {}
        Item(String nome, int quantidade, long total) {
            this.nome = nome;
            this.quantidade = quantidade;
            this.total = total;
        }
        String chave(int linha, int unidade) { return linha + "_" + unidade; }
        long valor(int unidade) { return total / quantidade + (unidade < total % quantidade ? 1 : 0); }
    }

    public String restaurante, moeda, data;
    public long total, ajuste;
    public Integer escala;
    public Long totalLido;
    public String moedaLida;

    int escala() { return escala == null ? 2 : escala; }

    String formatarValor(long valor) { return ValorDespesa.exibir(valor, moeda, escala()); }
    public Map<String, Long> partes;
    public List<Item> itens = new ArrayList<>();

    void validar() {
        if (restaurante.trim().isEmpty() || moeda == null || !moeda.matches("[A-Z]{3}"))
            throw new IllegalArgumentException("Informe o nome da despesa e a moeda.");
        java.util.Currency.getInstance(moeda);
        java.time.LocalDate.parse(data);
        if (partes != null) {
            if (total <= 0 || partes.values().stream().anyMatch(p -> p < 0) || partes.values().stream().noneMatch(p -> p > 0))
                throw new IllegalArgumentException("Informe um total positivo e ao menos uma parte positiva.");
            return;
        }
        long soma = ajuste;
        if (itens.isEmpty()) throw new IllegalArgumentException("Adicione um item.");
        for (Item item : itens) {
            if (item.nome.trim().isEmpty() || item.quantidade < 1 || item.quantidade > 999 || item.total <= 0)
                throw new IllegalArgumentException("Confira a descrição, a quantidade (1 a 999) e o valor de cada linha.");
            soma = Math.addExact(soma, item.total);
        }
        if (total <= 0 || soma != total)
            throw new IllegalArgumentException("Itens e ajustes diferem do cupom em " + formatarValor(Math.subtractExact(soma, total)) + ".");
    }

    // Maiores restos. A chave estável desempata centavos em todos os aparelhos.
    static Map<String, Long> repartir(long valor, Map<String, Long> pesos) {
        Map<String, Long> resultado = new TreeMap<>();
        Map<String, BigInteger> restos = new TreeMap<>();
        BigInteger soma = pesos.values().stream().map(BigInteger::valueOf).reduce(BigInteger.ZERO, BigInteger::add);
        if (soma.signum() <= 0) throw new IllegalArgumentException("Falta atribuir o consumo.");
        BigInteger absoluto = BigInteger.valueOf(valor).abs();
        BigInteger faltam = absoluto;
        for (var entrada : pesos.entrySet()) {
            if (entrada.getValue() < 0) throw new IllegalArgumentException("Peso inválido.");
            var partes = absoluto.multiply(BigInteger.valueOf(entrada.getValue())).divideAndRemainder(soma);
            resultado.put(entrada.getKey(), (valor < 0 ? partes[0].negate() : partes[0]).longValue());
            restos.put(entrada.getKey(), partes[1]);
            faltam = faltam.subtract(partes[0]);
        }
        var ordem = new ArrayList<>(restos.keySet());
        ordem.sort(Comparator.comparing(restos::get, Comparator.reverseOrder()));
        for (int i = 0; i < faltam.intValue(); i++) resultado.merge(ordem.get(i), valor < 0 ? -1L : 1L, Long::sum);
        return resultado;
    }

    Map<String, Long> consumo(Map<String, Map<String, Long>> escolhas) {
        return consumo(escolhas, Map.of());
    }

    Map<String, Long> consumo(Map<String, Map<String, Long>> escolhas, Map<String, Long> ajustes) {
        if (partes != null) return repartir(total, partes);
        Map<String, Long> valores = new TreeMap<>();
        for (int i = 0; i < itens.size(); i++) {
            Item item = itens.get(i);
            for (int j = 0; j < item.quantidade; j++) {
                String chave = item.chave(i, j);
                var pesos = pesos(escolhas, chave);
                if (pesos.isEmpty()) throw new IllegalArgumentException("Falta marcar " + item.nome + " (unidade " + (j+1) + ").");
                repartir(item.valor(j), pesos).forEach((uid, v) -> valores.merge(uid, v, Math::addExact));
            }
        }
        if (!ajustes.isEmpty()) {
            long soma = ajustes.values().stream().reduce(0L, Math::addExact);
            if (soma != ajuste) throw new IllegalArgumentException("Falta distribuir o ajuste de " + formatarValor(ajuste - soma) + ".");
            ajustes.forEach((uid, v) -> valores.merge(uid, v, Math::addExact));
            if (valores.values().stream().anyMatch(v -> v < 0))
                throw new IllegalArgumentException("Um desconto ultrapassou o consumo da pessoa.");
        } else if (ajuste != 0) {
            repartir(ajuste, valores).forEach((uid, v) -> valores.merge(uid, v, Math::addExact));
        }
        return valores;
    }

    static Map<String,Long> pesos(Map<String, Map<String, Long>> escolhas, String chave) {
        var pesos = new TreeMap<String,Long>();
        escolhas.forEach((uid, linhas) -> {
            long peso = linhas.getOrDefault(chave, 0L);
            if (peso > 0) pesos.put(uid, peso);
        });
        return pesos;
    }
}
