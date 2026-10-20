package com.vacari.gerupreco.util;

import com.vacari.gerupreco.model.firebase.Tracking;

/**
 * De quanto em quanto tempo o servidor le um link de loja.
 *
 * Os intervalos sao em horas e todos dividem 24: e isso que faz "a cada 3
 * horas a partir das 12" cair sempre nos mesmos horarios, dia apos dia.
 *
 * A lista e um subconjunto da que o servidor aceita (functions/src/schedule.js,
 * INTERVALS, que tambem tem 2, 4, 6 e 8). O seletor foi enxugado a pedido, e o
 * servidor ficou com a lista maior para uma opcao voltar mexendo so aqui.
 *
 * Um valor que o servidor aceita e o seletor nao oferece (6, por exemplo)
 * aparece no app como uma vez por dia, enquanto o servidor segue lendo de 6 em
 * 6 horas - e salvar o cadastro pelo dialogo o troca de fato para 24. Nenhum
 * cadastro tinha esses valores quando a lista foi enxugada.
 *
 * Sem dependencia do Android, para a regra ser testavel em teste de unidade.
 */
public final class CheckInterval {

    public static final int[] HOURS = {1, 3, 12, 24};

    /** O que vale quando o cadastro nao diz: uma vez por dia, ao meio-dia. */
    public static final int DEFAULT_HOURS = 24;
    public static final int DEFAULT_START_HOUR = 12;

    private CheckInterval() {
    }

    public static int hoursOf(Tracking tracking) {
        Integer hours = tracking.getIntervalHours();

        if (hours != null) {
            for (int option : HOURS) {
                if (option == hours) {
                    return hours;
                }
            }
        }

        return DEFAULT_HOURS;
    }

    public static int startHourOf(Tracking tracking) {
        Integer hour = tracking.getStartHour();
        return hour != null && hour >= 0 && hour <= 23 ? hour : DEFAULT_START_HOUR;
    }

    public static int indexOf(int hours) {
        for (int i = 0; i < HOURS.length; i++) {
            if (HOURS[i] == hours) {
                return i;
            }
        }
        return indexOf(DEFAULT_HOURS);
    }

    /**
     * De hora em hora a hora de inicio nao muda nada - toda hora e hora de ler.
     * A tela desliga o campo nesse caso, em vez de deixar a escolha parecer que
     * vale alguma coisa.
     */
    public static boolean usesStartHour(int hours) {
        return hours > 1;
    }
}
