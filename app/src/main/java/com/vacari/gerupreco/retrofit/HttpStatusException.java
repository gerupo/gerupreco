package com.vacari.gerupreco.retrofit;

import java.io.IOException;

/**
 * Resposta da Nota Parana fora da faixa 2xx. Carrega o codigo para a tela
 * poder separar "servidor fora do ar" (5xx) de "consulta recusada" sem ler
 * o texto da mensagem.
 */
public class HttpStatusException extends IOException {

    private final int code;

    public HttpStatusException(int code) {
        super("HTTP " + code);
        this.code = code;
    }

    public int getCode() {
        return code;
    }
}
