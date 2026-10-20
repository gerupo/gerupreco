package com.vacari.gerupreco.model.firebase;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import lombok.Getter;
import lombok.Setter;

/**
 * Um produto no rastreamento de precos (colecao "tracking").
 *
 * A descricao e copia do catalogo, pelo mesmo motivo do CartItem: a tela monta
 * sem depender de uma segunda consulta, e excluir o produto do catalogo nao
 * deixa linha orfa aqui.
 *
 * Preco e Double porque o Firestore nao tem tipo decimal - toda comparacao na
 * tela passa por BigDecimal antes de virar texto.
 */
@Getter
@Setter
@JsonIgnoreProperties(ignoreUnknown = true)
public class Tracking {

    /** Notifica todo aparelho que tem o app. */
    public static final String SCOPE_ALL = "GERAL";

    /** Notifica so o aparelho de deviceId. */
    public static final String SCOPE_DEVICE = "PARTICULAR";

    private String id;
    private String barCode;
    private String description;

    /** Vale so quando groupId e nulo; dentro de um grupo quem manda e o grupo. */
    private Double targetPrice;

    private String groupId;

    private String scope;

    /** ANDROID_ID do aparelho, quando o escopo e particular. */
    private String deviceId;

    private boolean active = true;

    /**
     * Ultimo preco que ja rendeu notificacao, e o estado inteiro da regra de
     * "uma vez por queda": nulo significa armado. A rotina no servidor volta a
     * nulo assim que o menor preco sobe acima do alvo.
     */
    private Double lastNotifiedPrice;

    private Long lastNotifiedAt;
    private Long lastCheckedAt;

    /**
     * Loja do rastreamento externo (ExternalSite), ou nulo para produto da Nota
     * Parana. E o campo que separa as duas partes da rodada no servidor, e o
     * nome e contrato com functions/src/sites.
     */
    private String site;

    /** O link colado pelo usuario, quando o rastreamento e externo. */
    private String url;

    /** De quantas em quantas horas o servidor le o link (CheckInterval). */
    private Integer intervalHours;

    /** A hora, 0 a 23, de onde o intervalo comeca a contar. */
    private Integer startHour;

    /** Ultimo preco lido no site. Escrito so pelo servidor. */
    private Double currentPrice;

    /** A capa do produto no site, em retrato. Escrito so pelo servidor. */
    private String imageUrl;

    /**
     * Por que a ultima leitura do link falhou, ou nulo se deu certo. Escrito so
     * pelo servidor, e e o que deixa a tela dizer que o link quebrou em vez de
     * seguir mostrando um preco velho.
     */
    private String checkError;

    /**
     * Escopo desconhecido ou ausente conta como geral: alerta que chega a todo
     * mundo incomoda, alerta que nao chega a ninguem passa despercebido.
     */
    @JsonIgnore
    public boolean isForAllDevices() {
        return !SCOPE_DEVICE.equals(scope);
    }

    @JsonIgnore
    public boolean isExternal() {
        return site != null && !site.trim().isEmpty();
    }

    @JsonIgnore
    public boolean isInGroup() {
        return groupId != null && !groupId.trim().isEmpty();
    }
}
