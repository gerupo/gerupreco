"use strict";

/**
 * Preco de um jogo na Steam.
 *
 * Aqui nao se le a pagina: a loja tem uma consulta publica por app
 * (appdetails), a mesma que alimenta o proprio site, e ela devolve o preco ja
 * na moeda do pais pedido. cc=br fixa o real, independente do idioma do link.
 */

/** O id do app, no caminho /app/<numero>/. Ancorado no dominio, como o da Xbox. */
const APP_ID = /^https?:\/\/store\.steampowered\.com\/app\/(\d+)/i;

function appId(url) {
  const match = APP_ID.exec(String(url || ""));
  return match ? match[1] : null;
}

/**
 * "basic" traz o nome e o is_free; "price_overview" o preco. Sem filtro a
 * resposta passa de 100 KB por jogo, quase tudo descricao e capturas de tela.
 */
function apiUrl(id) {
  return `https://store.steampowered.com/api/appdetails?appids=${id}&cc=br&l=portuguese&filters=basic,price_overview`;
}

/**
 * O preco vem em centavos (final: 5997 = R$ 59,97) e ja com o desconto da
 * promocao aplicado - e o que se paga hoje.
 *
 * Jogo gratuito nao tem price_overview, e vale zero: se alguem rastreia um
 * jogo que ficou gratis, e exatamente isso que quer saber.
 */
function parseResponse(body, id) {
  const entry = body && body[id];

  if (!entry || !entry.success || !entry.data) {
    throw new Error("app nao encontrado na Steam");
  }

  const { data } = entry;
  const title = data.name || null;
  const imageUrl = data.header_image || null;

  if (data.price_overview && Number.isFinite(Number(data.price_overview.final))) {
    return { price: Number(data.price_overview.final) / 100, title, imageUrl };
  }

  if (data.is_free) {
    return { price: 0, title, imageUrl };
  }

  throw new Error("jogo sem preco na Steam (ainda nao lancado ou fora de venda)");
}

/**
 * A capa em retrato (600x900), na mesma proporcao do poster da Xbox.
 *
 * Ela nao vem na resposta da API: o endereco e uma convencao do CDN da Steam, e
 * jogo antigo pode nao ter. Por isso quem chama confere se ela existe e, se
 * nao, fica com o header_image - largo, mas garantido.
 */
function posterUrl(id) {
  return `https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/${id}/library_600x900.jpg`;
}

module.exports = { appId, apiUrl, parseResponse, posterUrl };
