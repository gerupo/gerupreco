package com.vacari.gerupreco.retrofit;

import androidx.annotation.StringRes;

import com.vacari.gerupreco.R;

import java.io.InterruptedIOException;
import java.net.ConnectException;
import java.net.UnknownHostException;

/**
 * Traduz a falha de uma consulta a Nota Parana no texto que vai para a tela.
 *
 * A mensagem era um "Erro" seco, e o caso mais comum dela e a propria API
 * fora do ar (502 depois de minutos, ou nenhuma resposta): o usuario lia
 * aquilo como defeito do produto recem-cadastrado. O que importa separar e
 * de quem e a vez: esperar a Nota Parana voltar, ou conferir a internet do
 * aparelho.
 */
public final class ApiErrorMessage {

    private ApiErrorMessage() {
    }

    @StringRes
    public static int of(Throwable error) {
        if (error instanceof HttpStatusException) {
            return ((HttpStatusException) error).getCode() >= 500
                    ? R.string.api_error_unavailable
                    : R.string.api_error_generic;
        }

        // Sem DNS e o sintoma tipico de aparelho sem internet.
        if (error instanceof UnknownHostException) {
            return R.string.api_error_offline;
        }

        // Timeout de leitura ou de conexao, e conexao recusada: o aparelho
        // chegou na rede, quem nao respondeu foi o servidor. O
        // SocketTimeoutException do OkHttp e um InterruptedIOException, e o
        // timeout da chamada inteira tambem.
        if (error instanceof InterruptedIOException
                || error instanceof ConnectException) {
            return R.string.api_error_timeout;
        }

        return R.string.api_error_generic;
    }
}
