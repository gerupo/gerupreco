"use strict";

const { createSpacer } = require("../requestSpacer");
const xbox = require("./xbox");
const steam = require("./steam");

/**
 * Os sites que o rastreamento externo sabe ler.
 *
 * A chave e o valor do campo "site" no Firestore, e e contrato com o app
 * (ExternalSite.java): um site novo entra nos dois lados, com o mesmo nome. Os
 * padroes de link tambem estao repetidos la, para o app recusar um link que o
 * servidor nao conseguiria ler - sao duas linguagens, e as duas tem teste.
 *
 * Amazon e Mercado Livre ficaram de fora de proposito: os dois respondem a
 * consulta automatizada com pagina de bloqueio e apontam para as APIs oficiais.
 * Contornar isso e burlar o controle antiabuso deles; entram quando houver
 * credencial de API.
 */

/** Mais folga que os 6s da Nota Parana: a pagina da Xbox tem ~800 KB. */
const TIMEOUT_MS = 15000;

const USER_AGENT =
  "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) " +
  "Chrome/130.0.0.0 Safari/537.36";

/**
 * Um segundo entre consultas ao mesmo site. A rodada externa e pequena - so os
 * produtos que vencem naquela hora -, mas varios jogos da mesma loja sairiam em
 * rajada sem isto.
 */
const MIN_INTERVAL_MS = 1000;

const SITES = {
  XBOX: {
    label: "Xbox Store",
    spacer: createSpacer(MIN_INTERVAL_MS),
    idOf: xbox.productId,
    async read(id, get) {
      return xbox.parsePage(await get(xbox.pageUrl(id), "text"), id);
    },
  },
  STEAM: {
    label: "Steam",
    spacer: createSpacer(MIN_INTERVAL_MS),
    idOf: steam.appId,
    async read(id, get) {
      const result = steam.parseResponse(await get(steam.apiUrl(id), "json"), id);
      const poster = steam.posterUrl(id);

      // A capa e enfeite: se a conferencia falhar, fica a imagem larga, e a
      // leitura do preco nao cai junto.
      try {
        if (await get(poster, "exists")) {
          result.imageUrl = poster;
        }
      } catch (error) {
        // segue com o header_image
      }

      return result;
    },
  },
};

function isKnown(site) {
  return Object.prototype.hasOwnProperty.call(SITES, site);
}

function label(site) {
  return isKnown(site) ? SITES[site].label : site;
}

async function httpGet(url, as) {
  const response = await fetch(url, {
    method: as === "exists" ? "HEAD" : "GET",
    headers: { "User-Agent": USER_AGENT, "Accept-Language": "pt-BR,pt;q=0.9" },
    signal: AbortSignal.timeout(TIMEOUT_MS),
  });

  if (as === "exists") {
    return response.ok;
  }

  if (!response.ok) {
    throw new Error(`o site respondeu HTTP ${response.status}`);
  }

  return as === "json" ? response.json() : response.text();
}

/**
 * O preco atual e o nome do produto no site.
 *
 * Erro sobe como excecao com a mensagem que vai para o card do app - "link
 * invalido" e "a pagina mudou" pedem acoes diferentes de quem le.
 */
async function readPrice(site, url, get = httpGet) {
  if (!isKnown(site)) {
    throw new Error(`site desconhecido: ${site}`);
  }

  const entry = SITES[site];
  const id = entry.idOf(url);

  if (!id) {
    throw new Error(`o link nao e de um produto da ${entry.label}`);
  }

  await entry.spacer();
  return entry.read(id, get);
}

module.exports = { readPrice, isKnown, label, SITES };
