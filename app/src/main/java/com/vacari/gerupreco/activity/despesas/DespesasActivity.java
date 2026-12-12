package com.vacari.gerupreco.activity.despesas;

import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.credentials.*;
import androidx.credentials.exceptions.GetCredentialException;
import com.google.android.gms.tasks.Task;
import com.google.android.libraries.identity.googleid.*;
import com.google.firebase.auth.*;
import com.google.firebase.firestore.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.vacari.gerupreco.R;
import com.vacari.gerupreco.util.DeviceIdentity;
import java.io.*;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Consumer;

public class DespesasActivity extends AppCompatActivity {
    final ContasRepository repo = new ContasRepository();
    final FirebaseAuth auth = FirebaseAuth.getInstance();
    private String aparelho, grupo, contaId, tela = "inicio", foto, leitura = "";
    private LinearLayout painel;
    private ListenerRegistration listener;
    private ActivityResultLauncher<Uri> camera;
    private ActivityResultLauncher<String> galeria;
    private int etapa;
    private String cupomLocal, anexoEnviado, statusCupom;
    private boolean lendoCupom, salvando, alterado;
    private Button acaoPrimaria;
    private android.net.ConnectivityManager conexao;
    private Bundle camposRestaurados, camposDosItens;
    private final android.net.ConnectivityManager.NetworkCallback rede = new android.net.ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(android.net.Network network) { runOnUiThread(() -> atualizarRede()); }
        @Override public void onLost(android.net.Network network) { runOnUiThread(() -> atualizarRede()); }
        @Override public void onCapabilitiesChanged(android.net.Network network, android.net.NetworkCapabilities capacidades) {
            runOnUiThread(() -> atualizarRede());
        }
    };
    private ActivityResultLauncher<String> permissaoCamera;
    private Conta rascunho;
    private String despesaNotificada;
    private Map<String,String> pagamentosRascunho;
    private EditorCupom editor;
    private final LinkedHashMap<String,String> membros = new LinkedHashMap<>(), convidados = new LinkedHashMap<>();
    private int geracao;
    private String identificado;

    @Override protected void onCreate(Bundle salvo) {
        super.onCreate(salvo);
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { voltar(); }
        });
        setContentView(R.layout.activity_despesas);
        painel = findViewById(R.id.despesas_painel);
        conexao = getSystemService(android.net.ConnectivityManager.class);
        com.vacari.gerupreco.messaging.GeruMessagingService.canalDespesas(this);
        aparelho = DeviceIdentity.id(this);
        String despesa = getIntent().getStringExtra("despesa");
        if (despesa != null && despesa.matches("[\\w-]{1,128}"))
            despesaNotificada = salvo == null ? despesa : salvo.getString("despesaNotificada");
        permissaoCamera = registerForActivityResult(new ActivityResultContracts.RequestPermission(), concedida -> {
            if (concedida) fotografar();
            else erro(new IllegalArgumentException(getString(R.string.despesas_camera_permissao)));
        });
        camera = registerForActivityResult(new ActivityResultContracts.TakePicture(), ok -> {
            if (ok) prepararCupom(uriFoto()); else limparFotoTemporaria();
        });
        galeria = registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
            if (uri != null) prepararCupom(uri);
        });
        if (salvo != null) {
            etapa = salvo.getInt("etapa");
            alterado = salvo.getBoolean("alterado");
            camposRestaurados = salvo.getBundle("camposEditados");
            camposDosItens = salvo.getBundle("camposDosItens");
            cupomLocal = salvo.getString("cupomLocal");
            anexoEnviado = salvo.getString("anexoEnviado");
            statusCupom = salvo.getString("statusCupom");
            tela = salvo.getString("tela", "inicio");
            grupo = salvo.getString("grupo");
            contaId = salvo.getString("conta");
            foto = salvo.getString("foto");
            leitura = salvo.getString("leitura", "");
            rascunho = ContasRepository.JSON.fromJson(salvo.getString("rascunho"), Conta.class);
            var pagamentosSalvos = salvo.getBundle("pagamentos");
            if (pagamentosSalvos != null) {
                pagamentosRascunho = new LinkedHashMap<>();
                recuperarMapa(pagamentosSalvos, pagamentosRascunho);
            }
            recuperarMapa(salvo.getBundle("membros"), membros);
            recuperarMapa(salvo.getBundle("convidados"), convidados);
        }
        if (auth.getCurrentUser() == null) login();
        else if (salvo != null && uid().equals(salvo.getString("identificado"))) {
            identificado = uid(); retomar();
        }
        else identificar();
    }

    @Override protected void onStart() {
        super.onStart();
        conexao.registerDefaultNetworkCallback(rede);
        atualizarRede();
    }

    @Override protected void onStop() {
        conexao.unregisterNetworkCallback(rede);
        super.onStop();
    }

    boolean online() {
        var redeAtiva = conexao.getActiveNetwork();
        var capacidades = redeAtiva == null ? null : conexao.getNetworkCapabilities(redeAtiva);
        return capacidades != null && capacidades.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }

    private void atualizarRede() {
        if (isDestroyed()) return;
        findViewById(R.id.despesas_rede).setVisibility(online() ? android.view.View.GONE : android.view.View.VISIBLE);
    }

    private void recuperarMapa(Bundle bundle, Map<String,String> mapa) {
        if (bundle != null) for (String chave : bundle.keySet()) mapa.put(chave, bundle.getString(chave));
    }

    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putString("identificado", identificado);
        b.putString("despesaNotificada", despesaNotificada);
        if (editor != null) {
            alterado |= editor.alterado();
            b.putBundle("camposEditados", editor.estadoCampos());
            editor.guardar();
            if (rascunho.partes != null || etapa == 3) pagamentosRascunho = editor.pagamentosRascunho();
        }
        b.putBoolean("alterado", alterado);
        b.putBundle("camposDosItens", camposDosItens);
        if (pagamentosRascunho != null) {
            Bundle pagamentos = new Bundle();
            pagamentosRascunho.forEach(pagamentos::putString);
            b.putBundle("pagamentos", pagamentos);
        }
        b.putString("tela", tela); b.putString("grupo", grupo); b.putString("conta", contaId);
        b.putInt("etapa", etapa);
        b.putString("cupomLocal", cupomLocal);
        b.putString("anexoEnviado", anexoEnviado);
        b.putString("statusCupom", statusCupom);
        b.putString("foto", foto); b.putString("leitura", leitura);
        b.putString("rascunho", ContasRepository.JSON.toJson(rascunho));
        Bundle m = new Bundle(), c = new Bundle();
        membros.forEach(m::putString); convidados.forEach(c::putString);
        b.putBundle("membros", m); b.putBundle("convidados", c);
    }

    void pagina(String titulo) {
        geracao++;
        if (listener != null) { listener.remove(); listener = null; }
        editor = null;
        setTitle(titulo);
        limparPrimaria();
        painel.removeAllViews();
        painel.setGravity(android.view.Gravity.TOP);
        painel.animate().cancel();
        painel.setAlpha(1f);
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            painel.setAlpha(0f);
            painel.animate().alpha(1f).setDuration(getResources().getInteger(R.integer.despesas_transicao)).start();
        }
        findViewById(R.id.despesas_adicionar).setVisibility(android.view.View.GONE);
        ((ScrollView) findViewById(R.id.despesas_scroll)).scrollTo(0, 0);
        getSupportActionBar().setSubtitle(null);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        invalidateOptionsMenu();
    }

    @Override public boolean onSupportNavigateUp() { voltar(); return true; }

    @Override public boolean onCreateOptionsMenu(android.view.Menu menu) {
        if ("inicio".equals(tela) && identificado != null)
            menu.add(getString(R.string.despesas_trocar_conta)).setOnMenuItemClickListener(item -> {
                receber(repo.db.collection("despesaAparelhos").document(aparelho).delete(), ignored -> {
                    auth.signOut(); membros.clear(); convidados.clear(); login();
                });
                return true;
            });
        return super.onCreateOptionsMenu(menu) || menu.size() > 0;
    }

    void acaoAdicionar(String descricao, Runnable acao) {
        android.view.View fab = findViewById(R.id.despesas_adicionar);
        fab.setVisibility(android.view.View.VISIBLE);
        fab.setContentDescription(descricao);
        fab.setTooltipText(descricao);
        fab.setOnClickListener(v -> acao.run());
    }

    Button primaria(String nome, Runnable executar) {
        acaoPrimaria = findViewById(R.id.despesas_primaria);
        acaoPrimaria.setText(nome);
        acaoPrimaria.setContentDescription(nome);
        acaoPrimaria.setOnClickListener(v -> { mensagemFormulario(null); executar.run(); });
        findViewById(R.id.despesas_rodape).setVisibility(android.view.View.VISIBLE);
        carregandoAcao(false);
        return acaoPrimaria;
    }

    void limparPrimaria() {
        carregandoAcao(false);
        acaoPrimaria = null;
        findViewById(R.id.despesas_rodape).setVisibility(android.view.View.GONE);
        mensagemFormulario(null);
    }

    void executarAcao(java.util.function.Supplier<Task<Void>> operacao) {
        if (salvando) return;
        if (!online()) { mensagemFormulario(getString(R.string.despesas_sem_rede)); return; }
        salvando = true;
        carregandoAcao(true);
        operacao.get().addOnCompleteListener(this, tarefa -> {
            salvando = false;
            carregandoAcao(false);
            if (!tarefa.isSuccessful()) erroFormulario(tarefa.getException());
        });
    }

    void enviarDialogo(AlertDialog dialogo, LinearLayout campos, java.util.function.Supplier<Task<?>> operacao) {
        Button salvar = dialogo.getButton(AlertDialog.BUTTON_POSITIVE);
        TextView mensagem = campos.findViewById(R.id.despesas_erro_dialogo);
        if (mensagem == null) {
            mensagem = new TextView(this);
            mensagem.setId(R.id.despesas_erro_dialogo);
            campos.addView(mensagem);
        }
        TextView erroVisivel = mensagem;
        mensagem.setTextColor(getColor(R.color.despesas_erro));
        mensagem.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        mensagem.setVisibility(android.view.View.GONE);
        if (!online()) {
            mensagem.setText(R.string.despesas_sem_rede);
            mensagem.setVisibility(android.view.View.VISIBLE);
            return;
        }
        var progresso = new ProgressBar(this);
        progresso.setContentDescription(getString(R.string.despesas_salvando));
        campos.addView(progresso, new LinearLayout.LayoutParams(espaco(R.dimen.despesas_spinner), espaco(R.dimen.despesas_spinner)));
        salvar.setEnabled(false);
        dialogo.setCancelable(false);
        var cancelar = dialogo.getButton(AlertDialog.BUTTON_NEGATIVE);
        var opcional = dialogo.getButton(AlertDialog.BUTTON_NEUTRAL);
        if (opcional != null) opcional.setEnabled(false);
        if (cancelar != null) cancelar.setEnabled(false);
        operacao.get().addOnSuccessListener(this, tarefa -> dialogo.dismiss()).addOnFailureListener(this, erro -> {
            campos.removeView(progresso);
            erroVisivel.setText(textoErro(erro));
            erroVisivel.setVisibility(android.view.View.VISIBLE);
            salvar.setEnabled(true);
            dialogo.setCancelable(true);
            if (cancelar != null) cancelar.setEnabled(true);
            if (opcional != null) opcional.setEnabled(true);
        });
    }

    private void carregandoAcao(boolean carregando) {
        if (acaoPrimaria == null) return;
        acaoPrimaria.setEnabled(!carregando);
        acaoPrimaria.setTextColor(getColor(carregando ? android.R.color.transparent : R.color.on_primary_container));
        findViewById(R.id.despesas_enviando).setVisibility(carregando ? android.view.View.VISIBLE : android.view.View.GONE);
    }

    void mensagemFormulario(String mensagem) {
        TextView texto = findViewById(R.id.despesas_validacao);
        texto.setText(mensagem);
        texto.setVisibility(mensagem == null ? android.view.View.GONE : android.view.View.VISIBLE);
    }

    private void skeleton() {
        painel.removeAllViews();
        TextView mensagem = texto(getString(R.string.despesas_carregando));
        mensagem.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        for (int i = 0; i < 3; i++) {
            android.view.View bloco = new android.view.View(this);
            bloco.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            bloco.setBackgroundResource(R.drawable.bg_dialog);
            LinearLayout.LayoutParams tamanho = new LinearLayout.LayoutParams(-1, espaco(R.dimen.despesas_skeleton));
            tamanho.bottomMargin = espaco(R.dimen.space_stack_gap);
            painel.addView(bloco, tamanho);
        }
    }

    private void falhaLeitura(Runnable tentar) {
        painel.removeAllViews();
        vazio(getString(R.string.despesas_erro_leitura), "");
        primaria(getString(R.string.despesas_repetir), tentar);
    }

    private void vazio(String titulo, String instrucao) {
        painel.setGravity(android.view.Gravity.CENTER);
        ImageView icone = new ImageView(this);
        icone.setImageResource(R.drawable.ic_payments_24);
        icone.setColorFilter(getColor(R.color.primary_container));
        int lado = getResources().getDimensionPixelSize(R.dimen.module_icon_size_compact);
        painel.addView(icone, lado, lado);
        secao(titulo).setGravity(android.view.Gravity.CENTER);
        texto(instrucao).setGravity(android.view.Gravity.CENTER);
    }

    String dataExibida(String iso) {
        Locale idioma = Locale.getDefault();
        String formato = android.text.format.DateFormat.getBestDateTimePattern(idioma, "yMd");
        return LocalDate.parse(iso).format(java.time.format.DateTimeFormatter.ofPattern(formato, idioma));
    }

    Button contorno(String nome, Runnable acao) {
        Button b = (Button) getLayoutInflater().inflate(R.layout.despesas_contorno, painel, false);
        b.setText(nome); painel.addView(b); b.setOnClickListener(v -> acao.run()); return b;
    }

    void secundaria(String nome, Runnable acao) {
        Button b = (Button) getLayoutInflater().inflate(R.layout.despesas_secundaria, painel, false);
        b.setText(nome); painel.addView(b); b.setOnClickListener(v -> acao.run());
    }

    void linha(String titulo, String detalhe, Runnable abrir) {
        android.view.View card = getLayoutInflater().inflate(R.layout.despesas_linha, painel, false);
        ((TextView) card.findViewById(R.id.linha_titulo)).setText(titulo);
        TextView legenda = card.findViewById(R.id.linha_detalhe);
        legenda.setText(detalhe);
        if (detalhe.isEmpty()) legenda.setVisibility(android.view.View.GONE);
        card.setOnClickListener(v -> abrir.run());
        card.setMinimumHeight(espaco(R.dimen.despesas_toque));
        painel.addView(card);
    }

    int espaco(int recurso) { return getResources().getDimensionPixelSize(recurso); }

    void adicionar(android.view.View v) { painel.addView(v); }
    TextView texto(String s) {
        TextView v = new TextView(this);
        v.setTextAppearance(R.style.TextAppearance_GeruPreco_BodySm);
        int espaco = getResources().getDimensionPixelSize(R.dimen.space_base);
        v.setPadding(0, espaco, 0, espaco);
        v.setText(s); painel.addView(v); return v;
    }
    TextView secao(String s) {
        TextView v = texto(s);
        v.setTextAppearance(R.style.TextAppearance_GeruPreco_TitleMd);
        v.setAccessibilityHeading(true);
        return v;
    }
    Button botao(String s, Runnable r) {
        Button b = (Button) getLayoutInflater().inflate(R.layout.despesas_acao, painel, false);
        b.setText(s); painel.addView(b); b.setOnClickListener(v -> r.run()); return b;
    }
    LinearLayout camposDialogo() {
        LinearLayout campos = new LinearLayout(this);
        campos.setOrientation(LinearLayout.VERTICAL);
        int lateral = getResources().getDimensionPixelSize(R.dimen.space_container_padding);
        campos.setPadding(lateral, 0, lateral, 0);
        return campos;
    }

    LinearLayout colunas(LinearLayout container) {
        LinearLayout linha = new LinearLayout(this);
        linha.setBaselineAligned(false);
        (container == null ? painel : container).addView(linha);
        return linha;
    }

    LinearLayout coluna(LinearLayout linha) {
        LinearLayout coluna = new LinearLayout(this);
        coluna.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        if (linha.getChildCount() > 0) params.setMarginStart(getResources().getDimensionPixelSize(R.dimen.space_stack_gap));
        linha.addView(coluna, params);
        return coluna;
    }
    EditText campo(LinearLayout container, String dica, String valor) {
        TextView label = new TextView(this);
        label.setTextAppearance(R.style.TextAppearance_GeruPreco_BodySm);
        label.setText(dica); container.addView(label);
        EditText e = (EditText) getLayoutInflater().inflate(R.layout.despesas_campo, container, false);
        e.setId(android.view.View.generateViewId()); label.setLabelFor(e.getId());
        e.setText(valor);
        SeletoresDespesa.observar(e, () -> {
            if (e.hasFocus()) {
                e.setError(null);
                mensagemFormulario(null);
            }
        });
        container.addView(e);
        return e;
    }
    EditText campo(String dica, String valor) { return campo(painel, dica, valor); }
    String uid() { return Objects.requireNonNull(auth.getUid()); }
    private String textoErro(Exception erro) {
        if (!online()) return getString(R.string.despesas_sem_rede);
        if (erro instanceof IllegalArgumentException && erro.getMessage() != null) return erro.getMessage();
        if (erro instanceof com.google.firebase.functions.FirebaseFunctionsException funcao &&
                (funcao.getCode() == com.google.firebase.functions.FirebaseFunctionsException.Code.INVALID_ARGUMENT ||
                 funcao.getCode() == com.google.firebase.functions.FirebaseFunctionsException.Code.FAILED_PRECONDITION ||
                 funcao.getCode() == com.google.firebase.functions.FirebaseFunctionsException.Code.PERMISSION_DENIED) &&
                funcao.getMessage() != null) return funcao.getMessage();
        return getString(R.string.despesas_erro_generico);
    }

    void erro(Exception e) {
        com.google.android.material.snackbar.Snackbar.make(painel, textoErro(e),
                com.google.android.material.snackbar.Snackbar.LENGTH_LONG).show();
    }

    private <T> void receber(Task<T> tarefa, Consumer<T> ok) {
        int telaAtual = geracao;
        tarefa.addOnSuccessListener(this, v -> { if (telaAtual == geracao) ok.accept(v); })
                .addOnFailureListener(this, this::erro);
    }
    private void login() {
        identificado = null; tela = "inicio"; pagina(getString(R.string.despesas_titulo));
        getLayoutInflater().inflate(R.layout.despesas_login, painel, true);
        Button entrar = painel.findViewById(R.id.entrar_google);
        TextView status = painel.findViewById(R.id.status_login);
        entrar.setOnClickListener(v -> {
            entrar.setEnabled(false);
            status.setVisibility(android.view.View.VISIBLE);
            status.setText(getString(R.string.despesas_escolher_google));
            var opcao = new GetSignInWithGoogleOption.Builder(getString(R.string.default_web_client_id)).build();
            var pedido = new GetCredentialRequest.Builder().addCredentialOption(opcao).build();
            CredentialManager.create(this).getCredentialAsync(this, pedido, new CancellationSignal(),
                    getMainExecutor(), new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                public void onResult(GetCredentialResponse resposta) {
                    try {
                        var token = GoogleIdTokenCredential.createFrom(resposta.getCredential().getData()).getIdToken();
                        status.setText(getString(R.string.despesas_conectando));
                        auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null))
                                .addOnSuccessListener(ignored -> { if (!isDestroyed() && !isFinishing()) identificar(); })
                                .addOnFailureListener(e -> { entrar.setEnabled(true); status.setText(getString(R.string.despesas_login_falhou)); });
                    } catch (Exception e) { entrar.setEnabled(true); status.setText(getString(R.string.despesas_google_resposta)); }
                }
                public void onError(GetCredentialException e) {
                    entrar.setEnabled(true);
                    if (e instanceof androidx.credentials.exceptions.NoCredentialException)
                        status.setText(getString(R.string.despesas_google_sem_conta));
                    else if (e instanceof androidx.credentials.exceptions.GetCredentialCancellationException)
                        status.setText(getString(R.string.despesas_google_cancelado));
                    else status.setText(getString(R.string.despesas_google_falhou));
                }
            });
        });
    }
    private void identificar() {
        var pessoa = auth.getCurrentUser();
        pagina(getString(R.string.despesas_titulo));
        String nome = pessoa.getDisplayName();
        if (nome == null || nome.isBlank()) {
            texto(getString(R.string.despesas_google_sem_nome));
            botao(getString(R.string.despesas_outra_conta), () -> { auth.signOut(); login(); }); return;
        }
        texto(getString(R.string.despesas_vinculando, nome));
        botao(getString(R.string.despesas_repetir), this::identificar);
        receber(repo.identificar(pessoa.getUid(), nome, aparelho), ignored -> {
            if (!"aparelho-sem-id".equals(aparelho)) {
                com.google.firebase.messaging.FirebaseMessaging.getInstance().getToken()
                        .addOnSuccessListener(token -> {
                            if (pessoa.getUid().equals(auth.getUid()))
                                repo.db.collection("despesaAparelhos").document(aparelho).update("token", token);
                        });
            }
            identificado = uid(); retomar();
        });
    }

    private void retomar() {
        if (despesaNotificada != null) {
            contaId = despesaNotificada;
            despesaNotificada = null;
            detalhe();
            return;
        }
        switch (tela) {
            case "grupo" -> grupo();
            case "conta" -> detalhe();
            case "editor" -> editar();
            default -> inicio();
        }
    }

    @SuppressWarnings("unchecked")
    private void inicio() {
        tela = "inicio"; pagina(getString(R.string.despesas_titulo));
        getSupportActionBar().setSubtitle(auth.getCurrentUser().getDisplayName());
        acaoAdicionar(getString(R.string.despesas_adicionar_grupo), this::novoGrupo);
        skeleton();
        int paginaAtual = geracao;
        repo.grupos.whereArrayContains("membros", uid()).get().addOnSuccessListener(this, docs -> {
            if (paginaAtual != geracao) return;
            painel.removeAllViews();
            if (docs.isEmpty() && docs.getMetadata().isFromCache() && !online()) { falhaLeitura(this::inicio); return; }
            if (docs.isEmpty()) vazio(getString(R.string.despesas_grupo_vazio), getString(R.string.despesas_grupo_vazio_acao));
            else secao(getString(R.string.despesas_meus_grupos));
            for (var doc : docs) linha(doc.getString("nome"), String.join(", ", ((Map<String,String>)doc.get("nomes")).values()), () -> { grupo = doc.getId(); grupo(); });
        }).addOnFailureListener(this, e -> { if (paginaAtual == geracao) falhaLeitura(this::inicio); });
    }

    private void novoGrupo() {
        if (!online()) { erro(new IllegalStateException()); return; }
        receber(repo.pessoas.get(), docs -> {
            Map<String,String> opcoes = new HashMap<>();
            for (var doc : docs) opcoes.put(doc.getId(), doc.getString("nome"));
            SeletoresDespesa.participantes(this, opcoes, Set.of(uid()), this::nomearGrupo);
        });
    }

    private void nomearGrupo(Map<String,String> selecionados) {
        if (!selecionados.containsKey(uid())) {
            erro(new IllegalArgumentException(getString(R.string.despesas_grupo_responsavel)));
            return;
        }
        LinearLayout campos = camposDialogo();
        EditText nome = campo(campos, getString(R.string.despesas_grupo_nome), "");
        var dialogo = new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.despesas_novo_grupo).setView(campos)
                .setPositiveButton(R.string.despesas_criar, null).setNegativeButton(R.string.despesas_cancelar, null).show();
        var ref = repo.grupos.document();
        dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String valor = nome.getText().toString().trim();
            if (valor.isEmpty()) {
                nome.setError(getString(R.string.despesas_grupo_nome_invalido));
                nome.requestFocus();
                return;
            }
            enviarDialogo(dialogo, campos, () -> ref.set(Map.of("nome", valor, "nomes", selecionados,
                    "membros", new ArrayList<>(selecionados.keySet()), "autor", uid()))
                    .addOnSuccessListener(this, ignorado -> { grupo = ref.getId(); grupo(); }));
        });
    }

    @SuppressWarnings("unchecked")
    private void grupo() {
        tela = "grupo"; pagina(getString(R.string.despesas_grupo));
        var ref = repo.grupos.document(grupo);
        skeleton();
        int paginaAtual = geracao;
        ref.get().addOnSuccessListener(this, doc -> {
            if (paginaAtual != geracao) return;
            setTitle(doc.getString("nome"));
            membros.clear(); membros.putAll((Map<String,String>)doc.get("nomes"));
            getSupportActionBar().setSubtitle(String.join(", ", membros.values()));
            acaoAdicionar(getString(R.string.despesas_adicionar_despesa), () -> new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle(getString(R.string.despesas_nova_despesa)).setItems(new String[]{getString(R.string.despesas_tipo_simples), getString(R.string.despesas_tipo_completa)},
                            (d, tipo) -> novaDespesa(tipo == 0)).show());
            listener = ref.collection("resumos").addSnapshotListener((lista, falha) -> {
                if (paginaAtual != geracao) return;
                if (falha != null) { falhaLeitura(this::grupo); return; }
                painel.removeAllViews();
                painel.setGravity(android.view.Gravity.TOP);
                if (lista.isEmpty() && lista.getMetadata().isFromCache() && !online()) { falhaLeitura(this::grupo); return; }
                if (lista.isEmpty()) vazio(getString(R.string.despesas_despesa_vazia), getString(R.string.despesas_despesa_vazia_acao));
                else secao(getString(R.string.despesas_despesas_grupo));
                for (var linha : lista) linha(linha.getString("nome"), dataExibida(linha.getString("data")), () -> {
                    contaId = linha.getId(); detalhe();
                });
            });
        }).addOnFailureListener(this, e -> { if (paginaAtual == geracao) falhaLeitura(this::grupo); });
    }

    private void novaDespesa(boolean simples) {
        convidados.clear();
        if (membros.containsKey(uid())) convidados.put(uid(), membros.get(uid()));
        contaId = repo.contas.document().getId();
        leitura = "";
        etapa = 0;
        alterado = false;
        camposRestaurados = camposDosItens = null;
        limparFotos();
        rascunho = new Conta();
        rascunho.moeda = getPreferences(MODE_PRIVATE).getString("ultimaMoeda", "BRL");
        if (!SeletoresDespesa.moedaDisponivel(rascunho.moeda)) rascunho.moeda = "BRL";
        rascunho.escala = Dinheiro.escala(rascunho.moeda);
        pagamentosRascunho = null;
        rascunho.data = LocalDate.now().toString();
        if (simples) rascunho.partes = new LinkedHashMap<>();
        editar();
    }

    private void editar() {
        tela = "editor";
        boolean simples = rascunho.partes != null;
        pagina(simples ? getString(R.string.despesas_despesa_simples) : getString(R.string.despesas_despesa_completa));
        if (!simples) mostrarEtapa();
        if (simples || etapa == 0) {
            linha(getString(R.string.despesas_envolvidos), String.join(", ", convidados.values()), () ->
                    SeletoresDespesa.participantes(this, membros, convidados.keySet(), pessoas -> {
                        alterado |= !convidados.keySet().equals(pessoas.keySet());
                        if (editor != null) {
                            alterado |= editor.alterado();
                            camposRestaurados = editor.estadoCampos();
                            editor.guardar();
                            pagamentosRascunho = editor.pagamentosRascunho();
                        }
                        convidados.clear();
                        convidados.putAll(pessoas);
                        editar();
                    }));
        }
        if (!simples && etapa == 0) {
            Button avancar = primaria(getString(R.string.despesas_continuar_cupom), () -> mudarEtapa(1));
            avancar.setEnabled(!convidados.isEmpty());
            return;
        }
        if (!simples && etapa == 1) {
            mostrarCupom();
            return;
        }
        Map<String,String> pagadores = new LinkedHashMap<>();
        pagadores.put(uid(), auth.getCurrentUser().getDisplayName());
        pagadores.putAll(convidados);
        editor = new EditorCupom(this, rascunho, leitura, convidados, pagadores, pagamentosRascunho, !simples && etapa == 3);
        if (camposRestaurados != null) {
            editor.restaurarCampos(camposRestaurados);
            camposRestaurados = null;
        } else if (!simples && etapa == 2 && camposDosItens != null) {
            editor.restaurarCampos(camposDosItens);
        }
        if (!simples && etapa == 2) {
            primaria(getString(R.string.despesas_continuar_pagamento), () -> {
                try {
                    editor.conferir();
                    mudarEtapa(3);
                } catch (RuntimeException e) { erroFormulario(e); }
            });
            return;
        }
        primaria(simples ? getString(R.string.despesas_salvar_despesa) : getString(R.string.despesas_abrir_marcacao), this::publicar);
    }

    private void mostrarEtapa() {
        String[] titulos = {getString(R.string.despesas_participantes), getString(R.string.despesas_cupom), getString(R.string.despesas_itens), getString(R.string.despesas_pagamento)};
        var barra = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        barra.setProgressTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.primary_container)));
        barra.setMax(titulos.length);
        barra.setProgress(etapa + 1);
        barra.setContentDescription(getString(R.string.despesas_etapa_acessivel, etapa + 1, titulos.length));
        adicionar(barra);
        secao(getString(R.string.despesas_etapa_titulo, etapa + 1, titulos.length, titulos[etapa]));
    }

    private void mudarEtapa(int proxima) {
        if (editor != null) {
            alterado |= editor.alterado();
            if (etapa == 2) camposDosItens = editor.estadoCampos();
            editor.guardar();
            if (etapa == 3) pagamentosRascunho = editor.pagamentosRascunho();
        }
        etapa = proxima;
        editar();
    }

    private void publicar() {
        if (!online()) { mensagemFormulario(getString(R.string.despesas_sem_rede)); return; }
        try {
            Conta conta = editor.conferir();
            if (convidados.isEmpty()) throw new IllegalArgumentException(getString(R.string.despesas_envolvidos_obrigatorios));
            var pagamentos = editor.conferirPagamentos();
            String id = contaId;
            carregandoAcao(true);
            salvando = true;
            var envio = cupomLocal != null && anexoEnviado == null ? ImagemCupom.enviar(uid(), id, cupomLocal)
                    : com.google.android.gms.tasks.Tasks.forResult(anexoEnviado);
            envio.onSuccessTask(anexo -> {
                anexoEnviado = anexo;
                return repo.abrir(id, grupo, conta, convidados.keySet(), pagamentos, anexo);
            }).addOnSuccessListener(this, ignored -> {
                salvando = false;
                getPreferences(MODE_PRIVATE).edit().putString("ultimaMoeda", conta.moeda).apply();
                limparFotos();
                detalhe();
            }).addOnFailureListener(this, e -> {
                salvando = false;
                carregandoAcao(false);
                erroFormulario(e);
            });
        } catch (RuntimeException e) { salvando = false; carregandoAcao(false); erroFormulario(e); }
    }

    private void erroFormulario(Exception e) { mensagemFormulario(textoErro(e)); }

    private void mostrarCupom() {
        if (cupomLocal != null && new File(cupomLocal).isFile()) {
            ImageView previa = new ImageView(this);
            previa.setImageURI(Uri.fromFile(new File(cupomLocal)));
            previa.setScaleType(ImageView.ScaleType.FIT_CENTER);
            previa.setContentDescription(getString(R.string.despesas_cupom_previa));
            painel.addView(previa, new LinearLayout.LayoutParams(-1, espaco(R.dimen.despesas_previa_cupom)));
        }
        if (lendoCupom) {
            adicionar(new ProgressBar(this));
            texto(getString(R.string.despesas_cupom_lendo));
            return;
        }
        if (statusCupom != null) texto(statusCupom);
        contorno(cupomLocal == null ? getString(R.string.despesas_cupom_camera) : getString(R.string.despesas_cupom_outra_foto), this::fotografar);
        secundaria(getString(R.string.despesas_cupom_galeria), () -> galeria.launch("image/*"));
        primaria(cupomLocal == null ? getString(R.string.despesas_itens_manual) : getString(R.string.despesas_conferir_itens), () -> mudarEtapa(2));
    }

    private void fotografar() {
        if (checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            permissaoCamera.launch(android.Manifest.permission.CAMERA);
            return;
        }
        try {
            limparFotoTemporaria();
            File dir = new File(getCacheDir(), "cupons");
            dir.mkdirs();
            foto = File.createTempFile("cupom-", ".jpg", dir).getPath();
            camera.launch(uriFoto());
        } catch (Exception e) { erro(e); limparFotoTemporaria(); }
    }

    private Uri uriFoto() { return FileProvider.getUriForFile(this, getPackageName()+".provider", new File(foto)); }

    private void limparFotoTemporaria() {
        if (foto != null) { new File(foto).delete(); foto = null; }
    }

    private void descartarAnexoPendente() {
        if (anexoEnviado != null) {
            com.google.firebase.storage.FirebaseStorage.getInstance().getReference(anexoEnviado).delete();
            anexoEnviado = null;
        }
    }

    private void limparFotos() {
        limparFotoTemporaria();
        if (cupomLocal != null) new File(cupomLocal).delete();
        cupomLocal = anexoEnviado = statusCupom = null;
    }

    private void prepararCupom(Uri origem) {
        lendoCupom = true;
        statusCupom = null;
        editar();
        ImagemCupom.comprimir(getApplicationContext(), origem).addOnSuccessListener(this, arquivo -> {
            limparFotoTemporaria();
            if (cupomLocal != null) new File(cupomLocal).delete();
            cupomLocal = arquivo.getPath();
            alterado = true;
            descartarAnexoPendente();
            analisarFoto(arquivo);
        }).addOnFailureListener(this, e -> {
            limparFotoTemporaria();
            terminarLeitura(getString(R.string.despesas_cupom_imagem_erro));
        });
    }

    private void analisarFoto(File arquivo) {
        try (var imagem = getContentResolver().openInputStream(Uri.fromFile(arquivo))) {
            var bitmap = android.graphics.BitmapFactory.decodeStream(imagem);
            if (bitmap == null) throw new IOException(getString(R.string.despesas_cupom_imagem_ilegivel));
            var leitor = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
            leitor.process(InputImage.fromBitmap(bitmap, 0)).addOnSuccessListener(this, resultado -> {
                String texto = resultado.getText();
                if (texto.isBlank()) {
                    terminarLeitura(getString(R.string.despesas_cupom_sem_texto));
                    return;
                }
                try {
                    Set<String> baixaConfianca = new HashSet<>();
                    resultado.getTextBlocks().forEach(bloco -> bloco.getLines().forEach(linha -> {
                        if (linha.getConfidence() < 0.80f) baixaConfianca.add(linha.getText().trim());
                    }));
                    Conta lida = LeituraCupom.ler(texto, baixaConfianca, rascunho.moeda);
                    if (!SeletoresDespesa.moedaDisponivel(lida.moeda)) {
                        terminarLeitura(getString(R.string.despesas_moeda_cupom_indisponivel));
                        return;
                    }
                    camposDosItens = null;
                    rascunho = lida;
                    leitura = texto;
                    terminarLeitura(lida.itens.isEmpty() ? getString(R.string.despesas_cupom_sem_itens)
                            : getString(R.string.despesas_cupom_conferir));
                } catch (RuntimeException e) { terminarLeitura(getString(R.string.despesas_cupom_interpretacao_erro)); }
            }).addOnFailureListener(this, e -> terminarLeitura(getString(R.string.despesas_cupom_ocr_erro)))
                    .addOnCompleteListener(t -> { leitor.close(); bitmap.recycle(); });
        } catch (Exception e) { terminarLeitura(getString(R.string.despesas_cupom_ocr_erro)); }
    }

    private void terminarLeitura(String status) {
        lendoCupom = false;
        statusCupom = status;
        if ("editor".equals(tela) && etapa == 1) editar();
    }

    private void detalhe() {
        tela = "conta"; pagina(getString(R.string.despesas_conta));
        skeleton();
        listener = repo.contas.document(contaId).addSnapshotListener((doc, falha) -> {
            if (falha != null) {
                painel.removeAllViews();
                if (falha.getCode() == FirebaseFirestoreException.Code.PERMISSION_DENIED)
                    texto(getString(R.string.despesas_conta_acesso));
                else falhaLeitura(this::detalhe);
                return;
            }
            if (!doc.exists() || !(doc.get("participantes") instanceof List<?> participantes)
                    || !(participantes.contains(uid()) || uid().equals(doc.getString("autor")))) {
                painel.removeAllViews(); texto(getString(R.string.despesas_conta_acesso)); return;
            }
            grupo = doc.getString("grupo");
            limparPrimaria();
            painel.removeAllViews();
            new DetalheConta(this, contaId, new ContasRepository.Estado(doc)).mostrar();
        });
    }

    private void voltar() {
        switch (tela) {
            case "editor" -> {
                if (lendoCupom || salvando) return;
                if (rascunho.partes == null && etapa > 0) mudarEtapa(etapa - 1);
                else if (!alterado && (editor == null || !editor.alterado())) sairDoEditor();
                else new com.google.android.material.dialog.MaterialAlertDialogBuilder(this).setMessage(getString(R.string.despesas_descartar_titulo))
                        .setPositiveButton(getString(R.string.despesas_descartar), (d,i) -> sairDoEditor())
                        .setNegativeButton(getString(R.string.despesas_continuar_editando),null).show();
            }
            case "conta" -> { if (grupo != null) grupo(); else inicio(); }
            case "grupo" -> inicio();
            default -> finish();
        }
    }
    private void sairDoEditor() {
        descartarAnexoPendente();
        limparFotos();
        grupo();
    }

    @Override protected void onDestroy() {
        if (listener != null) listener.remove();
        super.onDestroy();
    }
}
