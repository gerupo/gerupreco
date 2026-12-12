package com.vacari.gerupreco.activity.despesas;

import android.widget.EditText;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.NumberFormat;
import java.text.ParsePosition;
import java.util.Currency;

final class ValorDespesa {
    static String exibir(long valor, String moeda, int escala) {
        NumberFormat formato = NumberFormat.getCurrencyInstance();
        formato.setCurrency(Currency.getInstance(moeda));
        formato.setMinimumFractionDigits(escala);
        formato.setMaximumFractionDigits(escala);
        return formato.format(BigDecimal.valueOf(valor, escala));
    }

    static void configurar(EditText campo, long inicial, boolean vazio, boolean negativo, Conta conta) {
        int escala = conta.escala();
        campo.setFontFeatureSettings("tnum");
        campo.setRawInputType(android.text.InputType.TYPE_CLASS_NUMBER |
                (negativo ? android.text.InputType.TYPE_NUMBER_FLAG_SIGNED : 0));
        Object anterior = campo.getTag(com.vacari.gerupreco.R.id.despesas_mascara);
        if (anterior instanceof android.text.TextWatcher observado) campo.removeTextChangedListener(observado);
        campo.setText(vazio ? "" : exibir(inicial, conta.moeda, escala));
        var mascara = new android.text.TextWatcher() {
            private boolean formatando;
            private String antes;
            public void beforeTextChanged(CharSequence s, int inicio, int removidos, int inseridos) {
                antes = s.toString();
            }
            public void onTextChanged(CharSequence s, int inicio, int antes, int inseridos) {}
            public void afterTextChanged(android.text.Editable texto) {
                if (formatando) return;
                String entrada = texto.toString();
                StringBuilder numerais = new StringBuilder();
                for (int i = 0; i < entrada.length(); i++) {
                    int digito = Character.digit(entrada.charAt(i), 10);
                    if (digito >= 0) numerais.append(digito);
                }
                String digitos = numerais.toString();
                boolean sinal = negativo && (entrada.indexOf('-') >= 0 || entrada.indexOf('−') >= 0);
                String valor;
                try {
                    long unidades = digitos.isEmpty() ? 0L : Long.parseLong((sinal ? "-" : "") + digitos);
                    valor = digitos.isEmpty() ? (sinal ? "-" : "") :
                            sinal && unidades == 0 ? "-" + exibir(0, conta.moeda, escala) :
                            exibir(unidades, conta.moeda, escala);
                    campo.setError(null);
                } catch (NumberFormatException e) {
                    valor = antes;
                    campo.setError(campo.getContext().getString(com.vacari.gerupreco.R.string.despesas_valor_invalido));
                }
                if (valor.equals(entrada)) return;
                formatando = true;
                texto.replace(0, texto.length(), valor);
                int ultimo = valor.length();
                while (ultimo > 0 && !Character.isDigit(valor.charAt(ultimo - 1)) && !valor.equals("-")) ultimo--;
                campo.setSelection(ultimo);
                formatando = false;
            }
        };
        campo.addTextChangedListener(mascara);
        campo.setTag(com.vacari.gerupreco.R.id.despesas_mascara, mascara);
        campo.setOnFocusChangeListener((v, foco) -> {
            if (foco) {
                int ultimo = campo.length();
                while (ultimo > 0 && !Character.isDigit(campo.getText().charAt(ultimo - 1))) ultimo--;
                campo.setSelection(ultimo);
            } else if (campo.length() > 0) {
                try { ler(campo, conta.moeda, escala); }
                catch (RuntimeException e) { campo.setError(campo.getContext().getString(com.vacari.gerupreco.R.string.despesas_valor_invalido)); }
            }
        });
    }

    static long ler(EditText campo, String moeda, int escala) {
        String texto = campo.getText().toString().strip();
        if (texto.isEmpty()) return 0;
        if (texto.equals("-" + exibir(0, moeda, escala))) return 0;
        DecimalFormat formato = (DecimalFormat) NumberFormat.getNumberInstance();
        formato.setParseBigDecimal(true);
        formato.setGroupingUsed(false);
        ParsePosition posicao = new ParsePosition(0);
        Number valor = formato.parse(texto, posicao);
        if (valor == null || posicao.getIndex() != texto.length()) {
            formato = (DecimalFormat) NumberFormat.getCurrencyInstance();
            formato.setCurrency(Currency.getInstance(moeda));
            formato.setParseBigDecimal(true);
            posicao = new ParsePosition(0);
            valor = formato.parse(texto, posicao);
        }
        if ((valor == null || posicao.getIndex() != texto.length()) && texto.matches("-?\\d+\\.\\d+"))
            valor = new BigDecimal(texto);
        else if (!(valor instanceof BigDecimal) || posicao.getIndex() != texto.length())
            throw new IllegalArgumentException(campo.getContext().getString(com.vacari.gerupreco.R.string.despesas_valor_invalido));
        return Dinheiro.emUnidades((BigDecimal) valor, escala);
    }
}
