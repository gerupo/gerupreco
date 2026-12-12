package com.vacari.gerupreco.activity.despesas;

import org.junit.Test;
import java.util.Map;
import java.math.BigDecimal;
import static org.junit.Assert.*;

public class ContaTest {
    @Test public void leituraPreservaMoedaSugeridaETotalDoCupomEIndicaRevisao() {
        var conta = LeituraCupom.ler("Cantina\n2 x Café 25,01\nTOTAL 25,01",
                java.util.Set.of("2 x Café 25,01"), "EUR");
        assertEquals("EUR", conta.moeda);
        assertEquals(Long.valueOf(2501L), conta.totalLido);
        assertTrue(conta.itens.get(0).revisar);
        assertEquals(2, conta.itens.get(0).quantidade);
    }

    @Test public void maiorRestoDistribuiCentavosERespeitaZero() {
        var pesos = Map.of("a", 1L, "b", 1L, "c", 1L);
        assertEquals(Map.of("a", 3334L, "b", 3333L, "c", 3333L), Conta.repartir(10000L, pesos));
        assertEquals(Map.of("a", 1L, "b", 0L, "c", 0L), Conta.repartir(1L, pesos));
        assertEquals(Map.of("a", 51L, "b", 25L, "c", 25L), Conta.repartir(101L, Map.of("a", 2L, "b", 1L, "c", 1L)));
        assertEquals(Map.of("a", 0L, "b", 101L), Conta.repartir(101L, Map.of("a", 0L, "b", 1000L)));
        assertThrows(IllegalArgumentException.class, () -> Conta.repartir(101L, Map.of("a", 0L)));
    }

    @Test public void menorUnidadeEConversaoExataPorMoeda() {
        assertEquals(0, Dinheiro.escala("JPY"));
        assertEquals(3, Dinheiro.escala("KWD"));
        assertEquals(2, new Conta().escala());
        assertEquals(100L, Dinheiro.emUnidades(new BigDecimal("100"), Dinheiro.escala("JPY")));
        assertThrows(ArithmeticException.class, () -> Dinheiro.emUnidades(new BigDecimal("100.01"), Dinheiro.escala("JPY")));
        assertEquals(620L, Dinheiro.converter(100L, 2, new BigDecimal("6.20"), 2));
        assertEquals(150L, Dinheiro.converter(100L, 2, new BigDecimal("149.5"), 0));
    }

    @Test public void precoUnitarioETotalEValidacaoDePagamentos() {
        assertEquals(120L, Dinheiro.totalDoItem(40L, 3));
        assertEquals(new BigDecimal("0.40"), Dinheiro.precoUnitario(120L, 3, 2));
        assertEquals(new BigDecimal("0.34"), Dinheiro.precoUnitario(101L, 3, 2));
        Dinheiro.validarPagadores(120L, Map.of("a", 80L, "b", 40L));
        assertThrows(IllegalArgumentException.class, () -> Dinheiro.validarPagadores(120L, Map.of()));
        assertThrows(IllegalArgumentException.class, () -> Dinheiro.validarPagadores(120L, Map.of("a", 80L)));
        assertThrows(IllegalArgumentException.class, () -> Dinheiro.validarPagadores(120L, Map.of("a", 130L, "b", -10L)));
    }

    @Test public void despesaSimplesDivideTotalSemItens() {
        Conta conta = new Conta();
        conta.restaurante = "Táxi";
        conta.moeda = "BRL";
        conta.data = "2026-12-11";
        conta.total = 1000;
        conta.partes = Map.of("ana", 2L, "bia", 1L);
        conta.validar();
        assertEquals(Map.of("ana", 667L, "bia", 333L), conta.consumo(Map.of()));
    }

    @Test public void jantarComPizzaCompartilhadaTresAguasEServico() {
        Conta conta = LeituraCupom.ler("Restaurante\nPizza 90,00\n3 x Água 30,00\nServiço 12,00\nTOTAL 132,00");
        conta.validar();
        var escolhas = Map.of("ana", Map.of("0_0",1L,"1_0",1L), "bruno", Map.of("0_0",1L),
                "carla",Map.of("1_1",1L,"1_2",1L));
        assertEquals(Map.of("ana",6050L,"bruno",4950L,"carla",2200L), conta.consumo(escolhas));
    }
    @Test public void descontoEPesosDesiguaisConservamCentavos() {
        var pesos = Map.of("a", 1L, "b", 2L, "c", 1L);
        assertEquals(Map.of("a",-1L,"b",-1L,"c",0L), Conta.repartir(-2, pesos));
        assertEquals(Map.of("a",25L,"b",51L,"c",25L), Conta.repartir(101, pesos));
    }
    @Test public void naoFechaSeFaltaUmaUnidade() {
        Conta conta = LeituraCupom.ler("Bar\n2 x Água 3,01\nTOTAL 3,01");
        assertThrows(IllegalArgumentException.class, () -> conta.consumo(Map.of("a", Map.of("0_0",1L))));
        assertEquals(151L, conta.itens.get(0).valor(0));
        assertEquals(150L, conta.itens.get(0).valor(1));
    }
    @Test public void ajusteManualPodeSerDistribuidoSemSeguirConsumo() {
        Conta conta = LeituraCupom.ler("Bar EUR\nVinho 15,00\nÁgua 5,00\nServiço 2,00\nTOTAL 22,00");
        var escolhas = Map.of("a",Map.of("0_0",1L),"b",Map.of("1_0",1L));
        assertEquals("EUR", conta.moeda);
        assertEquals(Map.of("a",1600L,"b",600L), conta.consumo(escolhas, Map.of("a",100L,"b",100L)));
        assertThrows(IllegalArgumentException.class, () -> conta.consumo(escolhas, Map.of("a",50L)));
    }
    @Test public void diferencaNoCupomPrecisaDeRevisao() {
        Conta conta = LeituraCupom.ler("Bar\nBatata 21,50\nTOTAL 20,50\nPIX 20,50");
        assertEquals(1, conta.itens.size());
        assertThrows(IllegalArgumentException.class, conta::validar);
    }
}
