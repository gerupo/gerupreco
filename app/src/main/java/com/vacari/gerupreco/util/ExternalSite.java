package com.vacari.gerupreco.util;

import com.vacari.gerupreco.R;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * As lojas que o rastreamento externo sabe ler.
 *
 * O nome de cada constante e o valor gravado no campo "site" do Firestore, e e
 * contrato com o servidor (functions/src/sites): um site novo entra nos dois
 * lados, com o mesmo nome. Os padroes de link tambem estao repetidos la - o app
 * os usa para recusar, ja no cadastro, um link que o servidor nao conseguiria
 * ler. Sem isso o erro so apareceria no card depois da primeira rodada.
 *
 * Os padroes comecam no esquema e no dominio de proposito. O link volta no
 * alerta e e aberto pelo toque, e as regras do Firestore sao publicas: sem a
 * ancora, um "intent://..." terminado em /games/store/x/<id> passaria por link
 * da Xbox, e o toque na notificacao abriria o que ele apontasse.
 *
 * Amazon e Mercado Livre ficaram de fora de proposito: os dois respondem a
 * consulta automatizada com pagina de bloqueio e apontam para as APIs
 * oficiais. Entram quando houver credencial de API.
 */
public enum ExternalSite {

    XBOX(R.string.site_xbox,
            "^https?://(?:www\\.)?xbox\\.com/(?:[a-z]{2}-[a-z]{2}/)?games/store/[^/]+/([a-z0-9]{12})(?:[/?#]|$)"),
    STEAM(R.string.site_steam, "^https?://store\\.steampowered\\.com/app/(\\d+)");

    /** O primeiro endereco num texto colado, que pode vir com frase em volta. */
    private static final Pattern URL = Pattern.compile("https?://\\S+", Pattern.CASE_INSENSITIVE);

    private final int labelRes;
    private final Pattern pattern;

    ExternalSite(int labelRes, String pattern) {
        this.labelRes = labelRes;
        this.pattern = Pattern.compile(pattern, Pattern.CASE_INSENSITIVE);
    }

    public int getLabelRes() {
        return labelRes;
    }

    /** Se o link aponta para um produto desta loja. */
    public boolean accepts(String url) {
        return url != null && pattern.matcher(url).find();
    }

    /**
     * O site de um rastreamento, ou nulo se o valor gravado for desconhecido -
     * um cadastro feito por uma versao mais nova do app, com um site que esta
     * ainda nao conhece.
     */
    public static ExternalSite fromKey(String key) {
        if (key == null) {
            return null;
        }

        for (ExternalSite site : values()) {
            if (site.name().equals(key)) {
                return site;
            }
        }

        return null;
    }

    /**
     * A loja a que o link pertence, ou nulo. Serve para pre-selecionar a escolha
     * e, antes de abrir um link, para garantir que ele e de uma loja conhecida.
     */
    public static ExternalSite detect(String url) {
        for (ExternalSite site : values()) {
            if (site.accepts(url)) {
                return site;
            }
        }

        return null;
    }

    /**
     * O link dentro do texto colado. O "compartilhar" das lojas costuma mandar
     * uma frase com o link no fim ("Confira A Plague Tale na Xbox: https://...").
     * Sem endereco nenhum, devolve o texto como veio, e a validacao do site e
     * quem recusa.
     */
    public static String extractUrl(String text) {
        if (text == null) {
            return "";
        }

        Matcher matcher = URL.matcher(text);
        return matcher.find() ? matcher.group() : text.trim();
    }
}
