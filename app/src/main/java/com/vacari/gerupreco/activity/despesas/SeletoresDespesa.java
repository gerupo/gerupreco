package com.vacari.gerupreco.activity.despesas;

import android.view.View;
import android.widget.*;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.vacari.gerupreco.R;
import com.vacari.gerupreco.util.StringUtil;
import java.util.*;
import java.util.function.Consumer;

final class SeletoresDespesa {
    private static final List<String> MOEDAS = List.of("BRL", "USD", "EUR");

    private SeletoresDespesa() {}

    static boolean moedaDisponivel(String codigo) { return MOEDAS.contains(codigo); }

    static void observar(EditText campo, Runnable mudou) {
        campo.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int inicio, int removidos, int inseridos) {}
            public void onTextChanged(CharSequence s, int inicio, int antes, int contagem) { mudou.run(); }
            public void afterTextChanged(android.text.Editable s) {}
        });
    }

    static String rotulo(Currency moeda) {
        return moeda.getCurrencyCode() + " · " + moeda.getSymbol() + " · " + moeda.getDisplayName();
    }

    static void moeda(DespesasActivity tela, Consumer<Currency> selecionar) {
        List<Currency> moedas = MOEDAS.stream().map(Currency::getInstance)
                .collect(java.util.stream.Collectors.toList());
        LinearLayout raiz = tela.camposDialogo();
        EditText busca = tela.campo(raiz, tela.getString(R.string.despesas_buscar_moeda), "");
        ListView lista = new ListView(tela);
        raiz.addView(lista, new LinearLayout.LayoutParams(-1,
                tela.getResources().getDimensionPixelSize(R.dimen.despesas_altura_seletor)));
        var dialogo = new MaterialAlertDialogBuilder(tela).setTitle(tela.getString(R.string.despesas_moeda))
                .setView(raiz).setNegativeButton(tela.getString(R.string.despesas_cancelar), null).create();
        Runnable filtrar = () -> {
            String termo = StringUtil.normalize(busca.getText().toString());
            List<Currency> filtradas = moedas.stream().filter(m -> StringUtil.normalize(rotulo(m)).contains(termo))
                    .collect(java.util.stream.Collectors.toList());
            lista.setAdapter(new ArrayAdapter<>(tela, android.R.layout.simple_list_item_1,
                    filtradas.stream().map(SeletoresDespesa::rotulo).collect(java.util.stream.Collectors.toList())));
            lista.setOnItemClickListener((parent, view, pos, id) -> {
                dialogo.dismiss();
                selecionar.accept(filtradas.get(pos));
            });
        };
        observar(busca, filtrar);
        filtrar.run();
        dialogo.show();
    }

    static void participantes(DespesasActivity tela, Map<String,String> opcoes, Set<String> iniciais,
                              Consumer<Map<String,String>> confirmar) {
        var dialogo = new BottomSheetDialog(tela);
        LinearLayout raiz = tela.camposDialogo();
        raiz.setPadding(raiz.getPaddingLeft(), tela.espaco(R.dimen.space_gutter), raiz.getPaddingRight(),
                tela.espaco(R.dimen.space_gutter));
        TextView titulo = new TextView(tela);
        titulo.setTextAppearance(R.style.TextAppearance_GeruPreco_HeadlineLg);
        titulo.setText(tela.getString(R.string.despesas_envolvidos));
        raiz.addView(titulo);
        EditText busca = tela.campo(raiz, tela.getString(R.string.despesas_buscar_participante), "");
        ListView lista = new ListView(tela);
        raiz.addView(lista, new LinearLayout.LayoutParams(-1, tela.espaco(R.dimen.despesas_altura_seletor)));
        var selecionados = new LinkedHashSet<>(iniciais);
        Button todos = (Button)tela.getLayoutInflater().inflate(R.layout.despesas_secundaria, raiz, false);
        raiz.addView(todos, 3);
        Button salvar = (Button)tela.getLayoutInflater().inflate(R.layout.despesas_acao, raiz, false);
        raiz.addView(salvar);
        Runnable atualizarAcoes = () -> {
            salvar.setText(tela.getString(R.string.despesas_confirmar_pessoas, selecionados.size()));
            salvar.setEnabled(!selecionados.isEmpty());
            todos.setText(selecionados.containsAll(opcoes.keySet()) ? tela.getString(R.string.despesas_limpar_selecao) : tela.getString(R.string.despesas_selecionar_todos));
        };
        List<String> ordem = new ArrayList<>(opcoes.keySet());
        ordem.sort(Comparator.comparing(opcoes::get, StringUtil.textComparator()));
        Runnable filtrar = () -> {
            String termo = StringUtil.normalize(busca.getText().toString());
            List<String> filtradas = ordem.stream().filter(uid -> StringUtil.normalize(opcoes.get(uid)).contains(termo))
                    .collect(java.util.stream.Collectors.toList());
            lista.setAdapter(new BaseAdapter() {
                public int getCount() { return filtradas.size(); }
                public Object getItem(int pos) { return filtradas.get(pos); }
                public long getItemId(int pos) { return pos; }
                public View getView(int pos, View reciclada, android.view.ViewGroup parent) {
                    View linha = reciclada == null ? tela.getLayoutInflater().inflate(R.layout.despesas_participante, parent, false) : reciclada;
                    String id = filtradas.get(pos);
                    String nome = opcoes.get(id);
                    TextView avatar = linha.findViewById(R.id.despesas_avatar);
                    avatar.setText(nome.isBlank() ? "?" : new String(Character.toChars(nome.codePointAt(0))).toUpperCase(Locale.getDefault()));
                    CheckBox caixa = linha.findViewById(R.id.despesas_participante);
                    linha.setOnClickListener(v -> caixa.performClick());
                    linha.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                    caixa.setOnCheckedChangeListener(null);
                    caixa.setText(nome);
                    caixa.setChecked(selecionados.contains(id));
                    caixa.setOnCheckedChangeListener((v, marcado) -> {
                        if (marcado) selecionados.add(id); else selecionados.remove(id);
                        atualizarAcoes.run();
                    });
                    return linha;
                }
            });
        };
        todos.setOnClickListener(v -> {
            if (selecionados.containsAll(opcoes.keySet())) selecionados.clear(); else selecionados.addAll(opcoes.keySet());
            atualizarAcoes.run();
            filtrar.run();
        });
        salvar.setOnClickListener(v -> {
            Map<String,String> resultado = new LinkedHashMap<>();
            ordem.stream().filter(selecionados::contains).forEach(uid -> resultado.put(uid, opcoes.get(uid)));
            dialogo.dismiss();
            confirmar.accept(resultado);
        });
        observar(busca, filtrar);
        atualizarAcoes.run();
        filtrar.run();
        raiz.setFocusableInTouchMode(true);
        raiz.requestFocus();
        dialogo.setContentView(raiz);
        dialogo.show();
        dialogo.getBehavior().setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
    }
}
