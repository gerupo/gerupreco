package com.vacari.gerupreco.activity.despesas;

import android.widget.*;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.vacari.gerupreco.R;
import java.time.LocalDate;
import java.util.*;

final class EditorCupom {
    private final DespesasActivity tela;
    private final Conta conta;
    private final EditText nome, total, ajuste;
    private final List<Linha> linhas = new ArrayList<>();
    private final Map<String,EditText> pesos = new LinkedHashMap<>();
    private final Map<String,TextView> parcelas = new LinkedHashMap<>();
    private LinearLayout lista;
    private final Map<String,EditText> camposPagadores = new LinkedHashMap<>();
    private CheckBox autorPagouTudo;
    private TextView totalDistribuido, somaItens;
    private android.os.Bundle estadoInicial;

    private class Linha {
        final EditText descricao, quantidade, valor;
        final LinearLayout raiz;
        final TextView derivado;
        final Spinner modo;
        final boolean revisar;
        Linha(Conta.Item item) {
            raiz = new LinearLayout(tela);
            raiz.setOrientation(LinearLayout.VERTICAL);
            int espaco = tela.getResources().getDimensionPixelSize(R.dimen.space_gutter);
            raiz.setPadding(espaco, espaco, espaco, espaco);
            raiz.setBackgroundResource(R.drawable.bg_dialog);
            descricao = tela.campo(raiz, tela.getString(R.string.despesas_produto), item.nome);
            validarAoSair(descricao, R.string.despesas_item_nome_invalido, () -> !descricao.getText().toString().isBlank());
            LinearLayout numeros = tela.colunas(raiz);
            quantidade = tela.campo(tela.coluna(numeros), tela.getString(R.string.despesas_quantidade), Integer.toString(item.quantidade));
            quantidade.setRawInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            validarAoSair(quantidade, R.string.despesas_item_quantidade_invalida, () -> {
                int unidades = Integer.parseInt(quantidade.getText().toString());
                return unidades >= 1 && unidades <= 999;
            });
            valor = tela.campo(tela.coluna(numeros), tela.getString(R.string.despesas_valor), "");
            boolean unitario = item.precoUnitario != null;
            revisar = item.revisar;
            configurarValor(valor, unitario ? item.precoUnitario : item.total, item.total == 0, false);
            modo = new Spinner(tela);
            modo.setAdapter(new ArrayAdapter<>(tela, android.R.layout.simple_spinner_dropdown_item,
                    new String[]{tela.getString(R.string.despesas_modo_total), tela.getString(R.string.despesas_modo_unitario)}));
            modo.setSelection(unitario ? 1 : 0);
            modo.setContentDescription(tela.getString(R.string.despesas_modo_preco));
            raiz.addView(modo);
            derivado = new TextView(tela);
            derivado.setTextAppearance(R.style.TextAppearance_GeruPreco_BodySm);
            tabular(derivado);
            raiz.addView(derivado);
            if (revisar) {
                TextView aviso = new TextView(tela);
                aviso.setText(tela.getString(R.string.despesas_item_incerteza));
                aviso.setTextColor(tela.getColor(R.color.despesas_aviso));
                aviso.setTextAppearance(R.style.TextAppearance_GeruPreco_BodySm);
                raiz.addView(aviso);
            }
            SeletoresDespesa.observar(quantidade, () -> { atualizar(); atualizarSomaItens(); });
            SeletoresDespesa.observar(valor, () -> { atualizar(); atualizarSomaItens(); });
            modo.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                public void onNothingSelected(AdapterView<?> parent) {}
                public void onItemSelected(AdapterView<?> parent, android.view.View view, int pos, long id) {
                    atualizar();
                    atualizarSomaItens();
                }
            });
            atualizar();
            Button remover = (Button)tela.getLayoutInflater().inflate(R.layout.despesas_secundaria, raiz, false);
            remover.setText(tela.getString(R.string.despesas_item_remover));
            remover.setTextColor(tela.getColor(R.color.despesas_erro));
            remover.setOnClickListener(v -> {
                int pos = linhas.indexOf(this);
                var layout = raiz.getLayoutParams();
                lista.removeView(raiz);
                linhas.remove(this);
                atualizarSomaItens();
                com.google.android.material.snackbar.Snackbar.make(lista, R.string.despesas_item_removido,
                        com.google.android.material.snackbar.Snackbar.LENGTH_LONG)
                        .setAction(R.string.despesas_desfazer, desfazer -> {
                            int volta = Math.min(pos, linhas.size());
                            linhas.add(volta, this);
                            lista.addView(raiz, volta, layout);
                            atualizarSomaItens();
                        }).show();
            });
            raiz.addView(remover);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = espaco;
            lista.addView(raiz, lp);
        }

        Conta.Item ler() {
            int unidades = quantidade.getText().toString().isBlank() ? 0 : Integer.parseInt(quantidade.getText().toString());
            long preco = ValorDespesa.ler(valor, conta.moeda, conta.escala());
            boolean unitario = modo.getSelectedItemPosition() == 1;
            var item = new Conta.Item(descricao.getText().toString().trim(), unidades,
                    unitario ? Dinheiro.totalDoItem(preco, unidades) : preco);
            item.precoUnitario = unitario ? preco : null;
            item.revisar = revisar;
            return item;
        }

        void atualizar() {
            try {
                Conta.Item item = ler();
                if (item.precoUnitario != null) derivado.setText(tela.getString(R.string.despesas_item_total, conta.formatarValor(item.total)));
                if (item.precoUnitario == null && item.quantidade > 0) {
                    long unitario = Dinheiro.emUnidades(Dinheiro.precoUnitario(item.total, item.quantidade, conta.escala()), conta.escala());
                    int rotulo = item.total % item.quantidade == 0
                            ? R.string.despesas_valor_unitario_exato : R.string.despesas_valor_unitario_aproximado;
                    derivado.setText(tela.getString(rotulo, conta.formatarValor(unitario)));
                }
            } catch (RuntimeException e) {
                derivado.setText(tela.getString(R.string.despesas_item_conferir));
            }
        }
    }

    EditorCupom(DespesasActivity tela, Conta conta, String leitura, Map<String,String> pessoas,
                Map<String,String> pagadores, Map<String,String> pagamentosSalvos, boolean etapaPagamento) {
        this.tela = tela;
        this.conta = conta;
        boolean simples = conta.partes != null;
        if (etapaPagamento) {
            nome = total = ajuste = null;
            tela.secao(conta.formatarValor(conta.total));
            montarPagadores(pagadores, pagamentosSalvos);
            estadoInicial = estadoCampos();
            return;
        }
        if (!leitura.isBlank()) tela.secundaria(tela.getString(R.string.despesas_cupom_conferir_texto), () -> new MaterialAlertDialogBuilder(tela)
                .setTitle(tela.getString(R.string.despesas_cupom_texto)).setMessage(leitura).setPositiveButton(tela.getString(R.string.despesas_voltar), null).show());
        nome = tela.campo(simples ? tela.getString(R.string.despesas_nome_despesa) : tela.getString(R.string.despesas_estabelecimento), conta.restaurante);
        validarAoSair(nome, R.string.despesas_nome_invalido, () -> !nome.getText().toString().isBlank());
        seletores();
        total = tela.campo(tela.getString(R.string.despesas_valor_total), "");
        configurarValor(total, conta.total, conta.total == 0, false);
        validarAoSair(total, R.string.despesas_total_invalido, () -> ValorDespesa.ler(total, conta.moeda, conta.escala()) > 0);
        if (simples) {
            ajuste = null;
            tabela(pessoas);
        } else {
            ajuste = tela.campo(tela.getString(R.string.despesas_ajuste), "");
            configurarValor(ajuste, conta.ajuste, false, true);
            tela.secao(tela.getString(R.string.despesas_itens_cupom));
            somaItens = tela.texto("");
            SeletoresDespesa.observar(total, this::atualizarSomaItens);
            SeletoresDespesa.observar(ajuste, this::atualizarSomaItens);
            lista = new LinearLayout(tela);
            lista.setOrientation(LinearLayout.VERTICAL);
            tela.adicionar(lista);
            for (Conta.Item item : conta.itens) linhas.add(new Linha(item));
            atualizarSomaItens();
            tela.acaoAdicionar(tela.getString(R.string.despesas_item_adicionar), () -> {
                Linha nova = new Linha(new Conta.Item("", 1, 0));
                linhas.add(nova);
                atualizarSomaItens();
                nova.descricao.requestFocus();
            });
        }
        if (simples) montarPagadores(pagadores, pagamentosSalvos);
        estadoInicial = estadoCampos();
    }

    private void tabular(TextView texto) { texto.setFontFeatureSettings("tnum"); }

    android.os.Bundle estadoCampos() {
        var estado = new android.os.Bundle();
        estado.putString("data", conta.data);
        estado.putString("moeda", conta.moeda);
        if (nome != null) estado.putString("nome", nome.getText().toString());
        if (total != null) estado.putString("total", total.getText().toString());
        if (ajuste != null) estado.putString("ajuste", ajuste.getText().toString());
        ArrayList<String> itens = new ArrayList<>();
        for (Linha linha : linhas) {
            itens.add(linha.descricao.getText().toString());
            itens.add(linha.quantidade.getText().toString());
            itens.add(linha.valor.getText().toString());
            itens.add(Integer.toString(linha.modo.getSelectedItemPosition()));
        }
        estado.putStringArrayList("itens", itens);
        pesos.forEach((uid, campo) -> estado.putString("parte_" + uid, campo.getText().toString()));
        camposPagadores.forEach((uid, campo) -> estado.putString("pagador_" + uid, campo.getText().toString()));
        if (autorPagouTudo != null) estado.putBoolean("autorPagouTudo", autorPagouTudo.isChecked());
        return estado;
    }

    void restaurarCampos(android.os.Bundle estado) {
        restaurar(nome, estado.getString("nome"));
        restaurar(total, estado.getString("total"));
        restaurar(ajuste, estado.getString("ajuste"));
        var itens = estado.getStringArrayList("itens");
        if (itens != null && itens.size() == linhas.size() * 4) for (int i = 0; i < linhas.size(); i++) {
            Linha linha = linhas.get(i);
            restaurar(linha.descricao, itens.get(i * 4));
            restaurar(linha.quantidade, itens.get(i * 4 + 1));
            restaurar(linha.valor, itens.get(i * 4 + 2));
            linha.modo.setSelection(Integer.parseInt(itens.get(i * 4 + 3)));
        }
        pesos.forEach((uid, campo) -> restaurar(campo, estado.getString("parte_" + uid)));
        camposPagadores.forEach((uid, campo) -> restaurar(campo, estado.getString("pagador_" + uid)));
        if (autorPagouTudo != null && estado.containsKey("autorPagouTudo"))
            autorPagouTudo.setChecked(estado.getBoolean("autorPagouTudo"));
    }

    private void restaurar(EditText campo, String valor) {
        if (campo == null || valor == null) return;
        Object mascara = campo.getTag(R.id.despesas_mascara);
        if (mascara instanceof android.text.TextWatcher watcher) {
            campo.removeTextChangedListener(watcher);
            campo.setText(valor);
            campo.addTextChangedListener(watcher);
        } else campo.setText(valor);
    }

    @SuppressWarnings("deprecation")
    boolean alterado() {
        var atual = estadoCampos();
        if (!estadoInicial.keySet().equals(atual.keySet())) return true;
        return atual.keySet().stream().anyMatch(chave -> !Objects.equals(atual.get(chave), estadoInicial.get(chave)));
    }

    private void montarPagadores(Map<String,String> pagadores, Map<String,String> pagamentosSalvos) {
        tela.secao(tela.getString(R.string.despesas_quem_pagou));
        autorPagouTudo = new CheckBox(tela);
        autorPagouTudo.setText(tela.getString(R.string.despesas_paguei_total));
        tela.adicionar(autorPagouTudo);
        LinearLayout campos = new LinearLayout(tela);
        campos.setOrientation(LinearLayout.VERTICAL);
        tela.adicionar(campos);
        pagadores.forEach((uid, pessoa) -> {
            EditText valor = tela.campo(campos, pessoa, "");
            configurarValor(valor, 0, true, false);
            if (pagamentosSalvos != null) valor.setText(pagamentosSalvos.getOrDefault(uid, ""));
            camposPagadores.put(uid, valor);
        });
        autorPagouTudo.setOnCheckedChangeListener((botao, marcado) ->
                campos.setVisibility(marcado ? android.view.View.GONE : android.view.View.VISIBLE));
        autorPagouTudo.setChecked(pagamentosSalvos == null);
    }

    Map<String,String> pagamentosRascunho() {
        if (autorPagouTudo == null || autorPagouTudo.isChecked()) return null;
        Map<String,String> valores = new LinkedHashMap<>();
        camposPagadores.forEach((uid, campo) -> valores.put(uid, campo.getText().toString()));
        return valores;
    }

    Map<String,Long> conferirPagamentos() {
        Map<String,Long> valores = new LinkedHashMap<>();
        if (autorPagouTudo.isChecked()) valores.put(tela.uid(), conta.total);
        else camposPagadores.forEach((uid, campo) -> {
            long valor = lerValor(campo);
            if (valor < 0) invalido(campo, R.string.despesas_valor_invalido);
            if (valor != 0) valores.put(uid, valor);
        });
        try { Dinheiro.validarPagadores(conta.total, valores); }
        catch (IllegalArgumentException | ArithmeticException e) {
            EditText primeiro = camposPagadores.values().stream().findFirst().orElse(null);
            invalido(primeiro, R.string.despesas_pagamento_diverge);
        }
        return valores;
    }


    private void seletores() {
        Button data = tela.contorno(tela.dataExibida(conta.data), () -> {});
        data.setOnClickListener(v -> {
            LocalDate dia = LocalDate.parse(conta.data);
            new android.app.DatePickerDialog(tela, (picker, ano, mes, numero) -> {
                conta.data = LocalDate.of(ano, mes + 1, numero).toString();
                data.setText(tela.dataExibida(conta.data));
            }, dia.getYear(), dia.getMonthValue() - 1, dia.getDayOfMonth()).show();
        });
        Button moeda = tela.contorno(SeletoresDespesa.rotulo(Currency.getInstance(conta.moeda)), () -> {});
        moeda.setOnClickListener(v -> escolherMoeda(moeda));
    }

    private void escolherMoeda(Button botao) {
        SeletoresDespesa.moeda(tela, selecionada -> {
            Map<EditText,Long> valores = new LinkedHashMap<>();
            List<EditText> campos = new ArrayList<>();
            try {
                campos.add(total);
                if (ajuste != null) campos.add(ajuste);
                linhas.forEach(l -> campos.add(l.valor));
                campos.addAll(camposPagadores.values());
                for (EditText campo : campos) if (campo.length() > 0)
                    valores.put(campo, ValorDespesa.ler(campo, conta.moeda, conta.escala()));
            } catch (RuntimeException e) { tela.erro(e); return; }
            int anterior = conta.escala();
            int novaEscala = Dinheiro.escala(selecionada.getCurrencyCode());
            try {
                valores.replaceAll((campo, valor) -> Dinheiro.emUnidades(java.math.BigDecimal.valueOf(valor, anterior), novaEscala));
            } catch (ArithmeticException e) {
                tela.erro(new IllegalArgumentException(tela.getString(R.string.despesas_moeda_casas)));
                return;
            }
            conta.moeda = selecionada.getCurrencyCode();
            conta.escala = novaEscala;
            botao.setText(SeletoresDespesa.rotulo(selecionada));
            campos.forEach(campo -> configurarValor(campo, valores.getOrDefault(campo, 0L),
                    !valores.containsKey(campo), campo == ajuste));
            atualizarParcelas();
            atualizarSomaItens();
        });
    }

    private void configurarValor(EditText campo, long inicial, boolean vazio, boolean negativo) {
        ValorDespesa.configurar(campo, inicial, vazio, negativo, conta);
    }

    private void tabela(Map<String,String> pessoas) {
        tela.secao(tela.getString(R.string.despesas_divisao_partes));
        pessoas.forEach((uid, pessoa) -> {
            LinearLayout linha = tela.colunas(null);
            LinearLayout detalhe = tela.coluna(linha);
            TextView nomePessoa = new TextView(tela);
            nomePessoa.setTextAppearance(R.style.TextAppearance_GeruPreco_TitleMd);
            nomePessoa.setText(pessoa);
            detalhe.addView(nomePessoa);
            TextView parcela = new TextView(tela);
            tabular(parcela);
            detalhe.addView(parcela);
            parcelas.put(uid, parcela);
            LinearLayout colunaPartes = tela.coluna(linha);
            EditText partes = tela.campo(colunaPartes, tela.getString(R.string.despesas_partes), Long.toString(conta.partes.getOrDefault(uid, 1L)));
            LinearLayout botoes = tela.colunas(colunaPartes);
            passo(botoes, "−", tela.getString(R.string.despesas_diminuir_partes, pessoa), partes, -1);
            passo(botoes, "+", tela.getString(R.string.despesas_aumentar_partes, pessoa), partes, 1);
            partes.setContentDescription(tela.getString(R.string.despesas_partes_de_pessoa, pessoa));
            partes.setRawInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            validarAoSair(partes, R.string.despesas_partes_invalidas, () -> Long.parseLong(partes.getText().toString()) >= 0);
            pesos.put(uid, partes);
            observar(partes);
        });
        totalDistribuido = tela.secao("");
        tabular(totalDistribuido);
        observar(total);
        atualizarParcelas();
    }

    private void passo(LinearLayout botoes, String sinal, String descricao, EditText partes, int passo) {
        var botao = new com.google.android.material.button.MaterialButton(tela);
        botao.setText(sinal);
        botao.setContentDescription(descricao);
        botao.setInsetTop(0);
        botao.setInsetBottom(0);
        botao.setPadding(0, 0, 0, 0);
        botao.setMinimumHeight(tela.espaco(R.dimen.despesas_toque));
        botoes.addView(botao, new LinearLayout.LayoutParams(0, -2, 1));
        botao.setOnClickListener(v -> {
            try {
                long atual = partes.length() == 0 ? 0 : Long.parseLong(partes.getText().toString());
                partes.setText(Long.toString(Math.max(0, Math.addExact(atual, passo))));
            } catch (ArithmeticException | NumberFormatException e) { partes.setError(tela.getString(R.string.despesas_partes_invalidas)); }
        });
    }

    private void observar(EditText campo) {
        campo.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) { atualizarParcelas(); }
            public void afterTextChanged(android.text.Editable s) {}
        });
    }

    private Map<String,Long> lerPesos() {
        Map<String,Long> valores = new LinkedHashMap<>();
        pesos.forEach((uid, campo) -> {
            long peso = Long.parseLong(campo.getText().toString());
            if (peso < 0) throw new IllegalArgumentException(tela.getString(R.string.despesas_partes_invalidas));
            valores.put(uid, peso);
        });
        return valores;
    }

    private void atualizarParcelas() {
        if (parcelas.isEmpty()) return;
        try {
            long valor = ValorDespesa.ler(total, conta.moeda, conta.escala());
            var divisao = Conta.repartir(valor, lerPesos());
            divisao.forEach((uid, parcela) -> parcelas.get(uid).setText(conta.formatarValor(parcela)));
            totalDistribuido.setText(tela.getString(R.string.despesas_total_distribuido, conta.formatarValor(divisao.values().stream().reduce(0L, Math::addExact))));
        } catch (RuntimeException e) {
            parcelas.values().forEach(v -> v.setText("—"));
            if (totalDistribuido != null) totalDistribuido.setText(tela.getString(R.string.despesas_partes_conferir));
        }
    }

    private void atualizarSomaItens() {
        if (somaItens == null) return;
        try {
            long itens = linhas.stream().map(Linha::ler).map(item -> item.total).reduce(0L, Math::addExact);
            long informado = ValorDespesa.ler(total, conta.moeda, conta.escala());
            long ajusteValor = ValorDespesa.ler(ajuste, conta.moeda, conta.escala());
            long diferenca = Math.subtractExact(Math.addExact(itens, ajusteValor), informado);
            boolean diverge = total.length() > 0 && diferenca != 0;
            boolean compararLeitura = conta.totalLido != null && conta.moeda.equals(conta.moedaLida);
            long diferencaLeitura = compararLeitura ? Math.subtractExact(Math.addExact(itens, ajusteValor), conta.totalLido) : 0;
            boolean avisoLeitura = diferencaLeitura != 0 && (!diverge || informado != conta.totalLido);
            somaItens.setTextColor(tela.getColor(diverge || avisoLeitura ? R.color.despesas_aviso : R.color.on_surface_variant));
            somaItens.setText(tela.getString(R.string.despesas_soma_itens, conta.formatarValor(itens)) +
                    (diverge ? "\n" + tela.getString(R.string.despesas_diferenca_total, conta.formatarValor(diferenca)) : "") +
                    (avisoLeitura ? "\n" + tela.getString(R.string.despesas_diferenca_cupom, conta.formatarValor(diferencaLeitura)) : ""));
        } catch (RuntimeException e) { somaItens.setText(tela.getString(R.string.despesas_itens_soma_invalida)); }
    }

    private void validarAoSair(EditText campo, int mensagem, java.util.function.BooleanSupplier valida) {
        var anterior = campo.getOnFocusChangeListener();
        campo.setOnFocusChangeListener((v, focado) -> {
            if (anterior != null) anterior.onFocusChange(v, focado);
            if (focado) return;
            boolean ok;
            try { ok = valida.getAsBoolean(); }
            catch (RuntimeException e) { ok = false; }
            campo.setError(ok ? null : tela.getString(mensagem));
        });
    }

    private void invalido(EditText campo, int mensagem, Object... argumentos) {
        String texto = tela.getString(mensagem, argumentos);
        if (campo != null) { campo.setError(texto); campo.requestFocus(); }
        throw new IllegalArgumentException(texto);
    }

    private long lerValor(EditText campo) {
        try { return ValorDespesa.ler(campo, conta.moeda, conta.escala()); }
        catch (RuntimeException e) { invalido(campo, R.string.despesas_valor_invalido); return 0; }
    }

    Conta conferir() {
        if (nome == null) { conta.validar(); return conta; }
        conta.restaurante = nome.getText().toString().trim();
        if (conta.restaurante.isEmpty()) invalido(nome, R.string.despesas_nome_invalido);
        conta.total = lerValor(total);
        if (conta.total <= 0) invalido(total, R.string.despesas_total_invalido);
        if (conta.partes != null) {
            for (EditText campo : pesos.values()) {
                try {
                    if (Long.parseLong(campo.getText().toString()) < 0) throw new NumberFormatException();
                } catch (NumberFormatException e) { invalido(campo, R.string.despesas_partes_invalidas); }
            }
            conta.partes = lerPesos();
            if (!conta.partes.isEmpty() && conta.partes.values().stream().noneMatch(peso -> peso > 0))
                invalido(pesos.values().iterator().next(), R.string.despesas_peso_positivo);
        } else {
            conta.ajuste = lerValor(ajuste);
            List<Conta.Item> conferidos = new ArrayList<>();
            for (Linha linha : linhas) {
                if (linha.descricao.getText().toString().isBlank()) invalido(linha.descricao, R.string.despesas_item_nome_invalido);
                try {
                    int quantidade = Integer.parseInt(linha.quantidade.getText().toString());
                    if (quantidade < 1 || quantidade > 999) throw new NumberFormatException();
                } catch (NumberFormatException e) { invalido(linha.quantidade, R.string.despesas_item_quantidade_invalida); }
                if (lerValor(linha.valor) <= 0) invalido(linha.valor, R.string.despesas_item_valor_invalido);
                conferidos.add(linha.ler());
            }
            conta.itens = conferidos;
            if (!conferidos.isEmpty()) {
                long soma = conferidos.stream().map(item -> item.total).reduce(conta.ajuste, Math::addExact);
                if (soma != conta.total)
                    invalido(total, R.string.despesas_diferenca_salvar, conta.formatarValor(Math.subtractExact(soma, conta.total)));
            }
        }
        conta.validar();
        return conta;
    }

    void guardar() {
        if (nome == null) return;
        conta.restaurante = nome.getText().toString().trim();
        try { conta.total = ValorDespesa.ler(total, conta.moeda, conta.escala()); } catch (RuntimeException ignored) {}
        if (conta.partes != null) {
            pesos.forEach((uid, campo) -> {
                try { conta.partes.put(uid, Long.parseLong(campo.getText().toString())); }
                catch (NumberFormatException ignored) {}
            });
        } else {
            try { conta.ajuste = ValorDespesa.ler(ajuste, conta.moeda, conta.escala()); } catch (RuntimeException ignored) {}
            conta.itens = new ArrayList<>();
            for (Linha linha : linhas) {
                try { conta.itens.add(linha.ler()); }
                catch (RuntimeException e) { conta.itens.add(new Conta.Item(linha.descricao.getText().toString(), 0, 0)); }
            }
        }
    }
}
