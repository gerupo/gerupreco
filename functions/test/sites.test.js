"use strict";

const test = require("node:test");
const assert = require("node:assert");

const xbox = require("../src/sites/xbox");
const steam = require("../src/sites/steam");
const sites = require("../src/sites");

/**
 * O formato da pagina real, reduzido ao que a leitura usa. A pagina de verdade
 * tem ~800 KB e traz dezenas de produtos - o relacionado mais barato vem antes
 * do jogo do link, e e ele que a busca pelo id precisa ignorar.
 */
function xboxPage(products) {
  const state = { core2: { products: { productSummaries: products } } };
  return `<html><script>window.__PRELOADED_STATE__ = ${JSON.stringify(state)};\n</script></html>`;
}

function purchaseable(...listPrices) {
  return {
    specificPrices: {
      purchaseable: listPrices.map((listPrice) => ({ listPrice, msrp: 299.95, currency: "BRL" })),
    },
  };
}

test("xbox: o id sai do link, em qualquer idioma e com ou sem barra no fim", () => {
  const id = "9ND0JVB184XL";
  assert.strictEqual(xbox.productId("https://www.xbox.com/pt-BR/games/store/a-plague-tale-requiem/9nd0jvb184xl"), id);
  assert.strictEqual(xbox.productId("https://www.xbox.com/en-US/games/store/a-plague-tale-requiem/9ND0JVB184XL/0010"), id);
  assert.strictEqual(xbox.productId("https://www.xbox.com/pt-BR/games/store/x/9nd0jvb184xl?ocid=x"), id);
  assert.strictEqual(xbox.productId("https://www.xbox.com/pt-BR/games/all-games"), null);
});

test("xbox: a consulta e sempre no mercado brasileiro", () => {
  assert.strictEqual(xbox.pageUrl("9ND0JVB184XL"), "https://www.xbox.com/pt-BR/games/store/x/9ND0JVB184XL");
});

test("xbox: pega o preco do produto do link, e nao o primeiro da pagina", () => {
  const html = xboxPage({
    "9RELACIONADO": { title: "Outro jogo", ...purchaseable(19.9) },
    "9ND0JVB184XL": { title: "A Plague Tale: Requiem", ...purchaseable(299.95) },
  });

  assert.deepStrictEqual(xbox.parsePage(html, "9ND0JVB184XL"), {
    price: 299.95,
    title: "A Plague Tale: Requiem",
    imageUrl: null,
  });
});

test("xbox: com desconto de assinante, vale o menor preco compravel", () => {
  const html = xboxPage({ "9ND0JVB184XL": { title: "Jogo", ...purchaseable(299.95, 239.96) } });
  assert.strictEqual(xbox.parsePage(html, "9ND0JVB184XL").price, 239.96);
});

test("xbox: pagina sem o estado, ou sem o produto, vira erro legivel", () => {
  assert.throws(() => xbox.parsePage("<html></html>", "9ND0JVB184XL"), /mudou de formato/);
  assert.throws(() => xbox.parsePage(xboxPage({}), "9ND0JVB184XL"), /nao encontrado/);
  assert.throws(
    () => xbox.parsePage(xboxPage({ "9ND0JVB184XL": { title: "Jogo", specificPrices: { purchaseable: [] } } }), "9ND0JVB184XL"),
    /sem preco/
  );
});

test("steam: o id sai do link", () => {
  assert.strictEqual(steam.appId("https://store.steampowered.com/app/1182900/A_Plague_Tale_Requiem/"), "1182900");
  assert.strictEqual(steam.appId("https://store.steampowered.com/app/1182900"), "1182900");
  assert.strictEqual(steam.appId("https://store.steampowered.com/bundle/123/"), null);
});

test("steam: o preco vem em centavos e ja com a promocao", () => {
  const body = {
    1182900: {
      success: true,
      data: { name: "A Plague Tale: Requiem", price_overview: { currency: "BRL", initial: 23990, final: 5997 } },
    },
  };

  assert.deepStrictEqual(steam.parseResponse(body, "1182900"), {
    price: 59.97,
    title: "A Plague Tale: Requiem",
    imageUrl: null,
  });
});

test("steam: jogo gratuito vale zero, e app inexistente vira erro", () => {
  assert.strictEqual(steam.parseResponse({ 570: { success: true, data: { name: "Dota 2", is_free: true } } }, "570").price, 0);
  assert.throws(() => steam.parseResponse({ 1: { success: false } }, "1"), /nao encontrado/);
  assert.throws(() => steam.parseResponse({ 2: { success: true, data: { name: "Em breve" } } }, "2"), /sem preco/);
});

test("so aceita o dominio da loja", () => {
  // O link volta no alerta e e aberto pelo toque.
  assert.strictEqual(xbox.productId("intent://x/games/store/x/9nd0jvb184xl#Intent;scheme=https;end"), null);
  assert.strictEqual(xbox.productId("https://golpe.example/www.xbox.com/pt-BR/games/store/x/9nd0jvb184xl"), null);
  assert.strictEqual(steam.appId("https://golpe.example/?store.steampowered.com/app/1182900"), null);
  assert.strictEqual(xbox.productId("https://xbox.com/games/store/x/9nd0jvb184xl"), "9ND0JVB184XL");
});

test("link que nao e do site escolhido falha antes de consultar", async () => {
  let consulted = false;
  const get = async () => {
    consulted = true;
  };

  await assert.rejects(sites.readPrice("XBOX", "https://store.steampowered.com/app/1182900/", get), /Xbox Store/);
  await assert.rejects(sites.readPrice("AMAZON", "https://www.amazon.com.br/dp/X", get), /desconhecido/);
  assert.strictEqual(consulted, false);
});

test("a leitura consulta o endereco montado pelo id", async () => {
  const urls = [];
  const get = async (url) => {
    urls.push(url);
    return { 1182900: { success: true, data: { name: "Jogo", price_overview: { final: 1000 } } } };
  };

  const result = await sites.readPrice("STEAM", "https://store.steampowered.com/app/1182900/x/", get);

  assert.strictEqual(result.price, 10);
  assert.match(urls[0], /appdetails\?appids=1182900&cc=br/);
});

test("xbox: a capa e o poster em retrato, ja reduzido", () => {
  const html = xboxPage({
    "9ND0JVB184XL": {
      title: "Jogo",
      images: { poster: { url: "https://store-images.s-microsoft.com/image/apps.1" }, boxArt: { url: "x" } },
      ...purchaseable(10),
    },
  });

  assert.strictEqual(xbox.parsePage(html, "9ND0JVB184XL").imageUrl, "https://store-images.s-microsoft.com/image/apps.1?w=120&h=180");
});

test("steam: usa a capa em retrato quando existe, e o header quando nao", async () => {
  const body = { 7: { success: true, data: { name: "Jogo", header_image: "https://cdn/header.jpg", price_overview: { final: 100 } } } };
  const read = (exists) =>
    sites.readPrice("STEAM", "https://store.steampowered.com/app/7/", async (url, as) => (as === "exists" ? exists : body));

  assert.match((await read(true)).imageUrl, /apps\/7\/library_600x900\.jpg$/);
  assert.strictEqual((await read(false)).imageUrl, "https://cdn/header.jpg");
});
