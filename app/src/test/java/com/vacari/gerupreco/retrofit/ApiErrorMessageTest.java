package com.vacari.gerupreco.retrofit;

import static org.junit.Assert.assertEquals;

import com.google.gson.JsonSyntaxException;
import com.vacari.gerupreco.R;

import org.junit.Test;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

public class ApiErrorMessageTest {

    @Test
    public void servidorForaDoArViraIndisponivel() {
        assertEquals(R.string.api_error_unavailable, ApiErrorMessage.of(new HttpStatusException(502)));
        assertEquals(R.string.api_error_unavailable, ApiErrorMessage.of(new HttpStatusException(503)));
    }

    @Test
    public void recusaDoClienteNaoCulpaOServidor() {
        assertEquals(R.string.api_error_generic, ApiErrorMessage.of(new HttpStatusException(404)));
    }

    @Test
    public void timeoutEConexaoRecusadaViramSemResposta() {
        assertEquals(R.string.api_error_timeout, ApiErrorMessage.of(new SocketTimeoutException("timeout")));
        assertEquals(R.string.api_error_timeout, ApiErrorMessage.of(new ConnectException("refused")));
    }

    @Test
    public void semDnsViraSemInternet() {
        assertEquals(R.string.api_error_offline, ApiErrorMessage.of(new UnknownHostException("menorpreco")));
    }

    @Test
    public void oRestoCaiNaMensagemGenerica() {
        assertEquals(R.string.api_error_generic, ApiErrorMessage.of(new IOException("x")));
        assertEquals(R.string.api_error_generic, ApiErrorMessage.of(new JsonSyntaxException("x")));
    }
}
