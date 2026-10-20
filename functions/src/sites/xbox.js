"use strict";

/**
 * Preco de um jogo na Xbox Store.
 *
 * A pagina e montada no navegador, mas o estado inteiro vem embutido no HTML
 * em window.__PRELOADED_STATE__ - e dali que o proprio site desenha o preco. A
 * leitura e um JSON.parse, sem navegador e sem raspar texto da tela.
 *
 * O estado traz dezenas de produtos (relacionados, complementos, pacotes), e o
 * primeiro "listPrice" do HTML quase nunca e o do jogo do link. Por isso a
 * busca e pelo id do produto, que esta no proprio link.
 */

/**
 * O id da Xbox Store: 12 caracteres, no ultimo trecho do caminho.
 *
 * Comeca no esquema e no dominio de proposito: o link volta no alerta e e
 * aberto pelo toque, e o cadastro e publico. Sem a ancora, um "intent://..."
 * terminado no formato da loja seria lido, notificado e aberto. O app tem o
 * mesmo padrao (ExternalSite.java).
 */
const PRODUCT_ID = /^https?:\/\/(?:www\.)?xbox\.com\/(?:[a-z]{2}-[a-z]{2}\/)?games\/store\/[^/]+\/([a-z0-9]{12})(?:[/?#]|$)/i;

const STATE = /window\.__PRELOADED_STATE__\s*=\s*(\{.*?\});\s*\n/s;

function productId(url) {
  const match = PRODUCT_ID.exec(String(url || ""));
  return match ? match[1].toUpperCase() : null;
}

/**
 * A URL consultada e montada a partir do id, e nao a colada pelo usuario: o
 * preco depende do mercado do caminho, e um link copiado em "en-US" voltaria
 * em dolar. O trecho do nome nao importa para o site - "x" serve.
 */
function pageUrl(id) {
  return `https://www.xbox.com/pt-BR/games/store/x/${id}`;
}

/**
 * Le o preco do HTML.
 *
 * Vale o menor entre os precos compraveis (specificPrices.purchaseable): e ali
 * que entram, alem do preco cheio, o desconto de assinante do Game Pass e as
 * promocoes com prazo. Foi pedido assim - quem rastreia assina o Game Pass, e
 * o preco que ele paga e o menor.
 *
 * Erro sobe com mensagem em portugues, porque e ela que aparece no card da
 * tela de rastreamento.
 */
function parsePage(html, id) {
  const match = STATE.exec(html);

  if (!match) {
    throw new Error("a pagina da Xbox mudou de formato (estado nao encontrado)");
  }

  let state;
  try {
    state = JSON.parse(match[1]);
  } catch (error) {
    throw new Error("a pagina da Xbox mudou de formato (estado ilegivel)");
  }

  const summaries = state && state.core2 && state.core2.products && state.core2.products.productSummaries;
  const product = summaries && summaries[id];

  if (!product) {
    throw new Error("produto nao encontrado na Xbox Store");
  }

  const prices = (product.specificPrices && product.specificPrices.purchaseable) || [];
  let price = null;

  for (const entry of prices) {
    const value = Number(entry.listPrice);

    if (Number.isFinite(value) && (price === null || value < price)) {
      price = value;
    }
  }

  if (price === null) {
    throw new Error("jogo sem preco de compra na Xbox Store");
  }

  return { price, title: product.title || null, imageUrl: posterUrl(product) };
}

/**
 * A capa em retrato (2:3), a mesma proporcao da Steam: com cada loja numa
 * proporcao, a coluna de imagens do card ficaria irregular.
 *
 * O original tem 2160 px de altura e mais de meio megabyte. O servidor de
 * imagens da Microsoft redimensiona pela URL, e 180 px de altura sobram para a
 * miniatura do card em qualquer densidade de tela.
 */
function posterUrl(product) {
  const images = product.images || {};
  const poster = images.poster || images.boxArt;

  if (!poster || !poster.url) {
    return null;
  }

  return `${poster.url}?w=120&h=180`;
}

module.exports = { productId, pageUrl, parsePage };
