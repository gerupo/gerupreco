"use strict";

/**
 * Quando sai a proxima rodada, e o que cada rodada consulta.
 *
 * Logica pura e testada, separada do daemon porque e conta de data - a classe de
 * codigo que erra em silencio e so aparece meses depois, num horario de verao ou
 * numa virada de ano.
 *
 * Dentro do container nao ha cron: o proprio processo se agenda. Por isso isto
 * existe aqui e nao num crontab.
 *
 * O processo acorda de hora em hora, porque o rastreamento externo deixa cada
 * produto escolher o proprio intervalo. A Nota Parana continua so nos quatro
 * horarios de sempre: os dados dela atrasam um dia, e consultar mais vezes so
 * gastaria a paciencia do IP para ver o mesmo lote.
 */

/** Os horarios da Nota Parana, em hora de Brasilia. */
const HOURS = [9, 12, 15, 18];

const HOUR_MS = 60 * 60 * 1000;

/**
 * Horario de Brasilia e deslocamento fixo desde 2019, quando o horario de verao
 * acabou no pais. A conta e uma subtracao, sem depender do banco de fusos do
 * sistema - o container alpine pode nem ter tzdata instalado, e ai um
 * toLocaleString("America/Sao_Paulo") devolveria UTC caladamente.
 */
const OFFSET_MS = 3 * HOUR_MS;

/**
 * Os intervalos aceitos para o rastreamento externo, em horas. Todos dividem 24,
 * e e isso que faz "a cada 6 horas a partir das 12" cair sempre nos mesmos
 * horarios, dia apos dia. O seletor do app (CheckInterval.java) oferece so
 * parte desta lista - 1, 3, 12 e 24 -, e a lista maior fica aqui para uma opcao
 * voltar mexendo so no app.
 */
const INTERVALS = [1, 2, 3, 4, 6, 8, 12, 24];

/** O que vale quando o cadastro nao diz, ou diz algo fora da lista. */
const DEFAULT_INTERVAL = 24;
const DEFAULT_START_HOUR = 12;

/**
 * O instante da proxima rodada - a proxima hora cheia -, estritamente depois de
 * `now`.
 *
 * "Estritamente" importa: sem isso, acordar exatamente na hora cheia devolveria
 * o mesmo horario de novo e o processo entraria num laco de timeouts de zero.
 * O offset de Brasilia e de horas inteiras, entao a hora cheia e a mesma nos
 * dois fusos.
 */
function nextRunAt(now = Date.now()) {
  return (Math.floor(now / HOUR_MS) + 1) * HOUR_MS;
}

/**
 * A hora cheia a que uma rodada pertence.
 *
 * Arredonda para a mais proxima, e nao para baixo: o timer pode disparar alguns
 * milissegundos antes da hora, e 11:59:59.998 truncado viraria a rodada das 11.
 */
function slotOf(now = Date.now()) {
  return Math.round(now / HOUR_MS) * HOUR_MS;
}

/** A hora do dia, 0 a 23, em Brasilia. */
function hourOf(slot) {
  return new Date(slot - OFFSET_MS).getUTCHours();
}

function isNotaParanaSlot(slot) {
  return HOURS.includes(hourOf(slot));
}

function intervalOf(tracking) {
  const hours = Number(tracking.intervalHours);
  return INTERVALS.includes(hours) ? hours : DEFAULT_INTERVAL;
}

function startHourOf(tracking) {
  const hour = Number(tracking.startHour);
  return Number.isInteger(hour) && hour >= 0 && hour <= 23 ? hour : DEFAULT_START_HOUR;
}

/**
 * Se o rastreamento externo e consultado nesta rodada.
 *
 * Os horarios sao contados a partir da hora de inicio: 6 horas a partir das 12
 * da 12, 18, 0 e 6. A conta e em modulo, nao "passou o intervalo desde a ultima
 * leitura", para o horario escolhido ser o horario em que ele de fato roda - uma
 * rodada atrasada ou um servidor parado nao empurram a agenda para frente.
 *
 * Quem nunca foi lido entra na proxima rodada, seja qual for o horario: um
 * produto cadastrado as 13h com leitura diaria ao meio-dia passaria 23 horas
 * sem preco na tela, e um link que o servidor nao consegue ler so seria
 * descoberto no dia seguinte. Leitura que falhou conta como lida - senao um
 * link quebrado seria consultado toda hora.
 */
function isDue(tracking, slot) {
  if (tracking.lastCheckedAt == null && tracking.checkError == null) {
    return true;
  }

  const interval = intervalOf(tracking);
  const elapsed = hourOf(slot) - startHourOf(tracking);

  return ((elapsed % interval) + interval) % interval === 0;
}

/**
 * Rotulo em hora de Brasilia, para o log e para o /health. Montado a mao pelo
 * mesmo motivo do offset: nao depender de tzdata no container.
 */
function format(at) {
  const local = new Date(at - OFFSET_MS);

  const pad = (n) => String(n).padStart(2, "0");

  return (
    `${pad(local.getUTCDate())}/${pad(local.getUTCMonth() + 1)}/${local.getUTCFullYear()} ` +
    `${pad(local.getUTCHours())}:${pad(local.getUTCMinutes())} (Brasilia)`
  );
}

module.exports = {
  nextRunAt,
  slotOf,
  hourOf,
  isNotaParanaSlot,
  isDue,
  intervalOf,
  format,
  HOURS,
  INTERVALS,
  OFFSET_MS,
};
