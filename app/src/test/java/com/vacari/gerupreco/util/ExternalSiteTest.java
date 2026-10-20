package com.vacari.gerupreco.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.vacari.gerupreco.model.firebase.Tracking;

import org.junit.Test;

/**
 * Os padroes de link repetem os de functions/src/sites, que tem os mesmos casos
 * em sites.test.js. Mudar um lado sem o outro faz o app aceitar um link que o
 * servidor nao le, ou recusar um que ele leria.
 */
public class ExternalSiteTest {

    private static final String XBOX_URL =
            "https://www.xbox.com/pt-BR/games/store/a-plague-tale-requiem/9nd0jvb184xl";

    private static final String STEAM_URL =
            "https://store.steampowered.com/app/1182900/A_Plague_Tale_Requiem/";

    @Test
    public void xboxAceitaQualquerIdiomaEComplemento() {
        assertTrue(ExternalSite.XBOX.accepts(XBOX_URL));
        assertTrue(ExternalSite.XBOX.accepts(
                "https://www.xbox.com/en-US/games/store/a-plague-tale-requiem/9ND0JVB184XL/0010"));
        assertTrue(ExternalSite.XBOX.accepts(
                "https://www.xbox.com/pt-BR/games/store/x/9nd0jvb184xl?ocid=x"));
        assertFalse(ExternalSite.XBOX.accepts("https://www.xbox.com/pt-BR/games/all-games"));
    }

    @Test
    public void steamSoAceitaApp() {
        assertTrue(ExternalSite.STEAM.accepts(STEAM_URL));
        assertTrue(ExternalSite.STEAM.accepts("https://store.steampowered.com/app/1182900"));
        assertFalse(ExternalSite.STEAM.accepts("https://store.steampowered.com/bundle/123/"));
    }

    @Test
    public void linkDeUmaLojaNaoServeParaOutra() {
        assertFalse(ExternalSite.XBOX.accepts(STEAM_URL));
        assertFalse(ExternalSite.STEAM.accepts(XBOX_URL));
    }

    /**
     * O link volta no alerta e e aberto pelo toque. Sem a ancora no dominio,
     * qualquer endereco terminado no formato da loja passaria.
     */
    @Test
    public void soAceitaODominioDaLoja() {
        assertFalse(ExternalSite.XBOX.accepts(
                "intent://x/games/store/x/9nd0jvb184xl#Intent;scheme=https;end"));
        assertFalse(ExternalSite.XBOX.accepts(
                "https://golpe.example/www.xbox.com/pt-BR/games/store/x/9nd0jvb184xl"));
        assertFalse(ExternalSite.STEAM.accepts(
                "https://golpe.example/?store.steampowered.com/app/1182900"));
        assertTrue(ExternalSite.XBOX.accepts("https://xbox.com/games/store/x/9nd0jvb184xl"));
    }

    @Test
    public void detectaALojaPeloLink() {
        assertEquals(ExternalSite.XBOX, ExternalSite.detect(XBOX_URL));
        assertEquals(ExternalSite.STEAM, ExternalSite.detect(STEAM_URL));
        assertNull(ExternalSite.detect("https://www.amazon.com.br/dp/B0CFPJYX7P"));
    }

    @Test
    public void siteDesconhecidoNaoQuebra() {
        assertEquals(ExternalSite.XBOX, ExternalSite.fromKey("XBOX"));
        assertNull(ExternalSite.fromKey("AMAZON"));
        assertNull(ExternalSite.fromKey(null));
    }

    @Test
    public void tiraOLinkDaFraseDoCompartilhar() {
        assertEquals(XBOX_URL, ExternalSite.extractUrl("Confira na Xbox: " + XBOX_URL));
        assertEquals(XBOX_URL, ExternalSite.extractUrl("  " + XBOX_URL + "\n"));
        assertEquals("sem link", ExternalSite.extractUrl(" sem link "));
        assertEquals("", ExternalSite.extractUrl(null));
    }

    @Test
    public void intervaloForaDaListaViraUmaVezPorDia() {
        Tracking tracking = new Tracking();
        assertEquals(24, CheckInterval.hoursOf(tracking));
        assertEquals(12, CheckInterval.startHourOf(tracking));

        tracking.setIntervalHours(5);
        tracking.setStartHour(30);
        assertEquals(24, CheckInterval.hoursOf(tracking));
        assertEquals(12, CheckInterval.startHourOf(tracking));

        tracking.setIntervalHours(3);
        tracking.setStartHour(0);
        assertEquals(3, CheckInterval.hoursOf(tracking));
        assertEquals(0, CheckInterval.startHourOf(tracking));
    }

    @Test
    public void deHoraEmHoraNaoUsaHoraDeInicio() {
        assertFalse(CheckInterval.usesStartHour(1));
        assertTrue(CheckInterval.usesStartHour(24));
    }
}
