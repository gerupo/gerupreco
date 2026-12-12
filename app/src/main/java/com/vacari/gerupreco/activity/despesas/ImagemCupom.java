package com.vacari.gerupreco.activity.despesas;

import com.vacari.gerupreco.R;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageMetadata;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.concurrent.ForkJoinPool;

final class ImagemCupom {
    static final long LIMITE = 4L * 1024 * 1024;

    private ImagemCupom() {}

    static Task<File> comprimir(Context contexto, Uri original) {
        return Tasks.call(ForkJoinPool.commonPool(), () -> {
            File pasta = new File(contexto.getCacheDir(), "cupons");
            if (!pasta.isDirectory() && !pasta.mkdirs()) throw new IOException(contexto.getString(R.string.despesas_storage_preparar));
            Bitmap imagem = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contexto.getContentResolver(), original),
                    (decoder, info, source) -> {
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        int largura = info.getSize().getWidth();
                        int altura = info.getSize().getHeight();
                        int ladoMaior = Math.max(largura, altura);
                        if (ladoMaior > 2400) decoder.setTargetSize(Math.max(1, largura * 2400 / ladoMaior),
                                Math.max(1, altura * 2400 / ladoMaior));
                    });
            File destino = File.createTempFile("anexo-", ".jpg", pasta);
            try {
                try (FileOutputStream fluxo = new FileOutputStream(destino)) {
                    if (!imagem.compress(Bitmap.CompressFormat.JPEG, 82, fluxo))
                        throw new IOException(contexto.getString(R.string.despesas_storage_comprimir));
                }
                if (destino.length() > LIMITE) throw new IOException(contexto.getString(R.string.despesas_storage_limite));
                return destino;
            } catch (IOException e) {
                destino.delete();
                throw e;
            } finally { imagem.recycle(); }
        });
    }

    static Task<String> enviar(String uid, String id, String caminho) {
        String destino = "cupons/" + uid + "/" + id + "/" + new File(caminho).getName();
        return FirebaseStorage.getInstance().getReference(destino)
                .putFile(Uri.fromFile(new File(caminho)), new StorageMetadata.Builder().setContentType("image/jpeg").build())
                .onSuccessTask(arquivo -> Tasks.forResult(destino));
    }

    static void mostrar(DespesasActivity tela, String caminho) {
        var dialogo = new com.google.android.material.dialog.MaterialAlertDialogBuilder(tela)
                .setMessage(tela.getString(R.string.despesas_cupom_carregando)).setNegativeButton(tela.getString(R.string.despesas_cancelar), null).show();
        FirebaseStorage.getInstance().getReference(caminho).getBytes(LIMITE)
                .addOnSuccessListener(tela, bytes -> {
                    if (!dialogo.isShowing()) return;
                    dialogo.dismiss();
                    Bitmap bitmap = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                    if (bitmap == null) { tela.erro(new IOException(tela.getString(R.string.despesas_cupom_erro))); return; }
                    var foto = new android.widget.ImageView(tela);
                    foto.setContentDescription(tela.getString(R.string.despesas_cupom_foto));
                    foto.setImageBitmap(bitmap);
                    foto.setAdjustViewBounds(true);
                    new com.google.android.material.dialog.MaterialAlertDialogBuilder(tela)
                            .setTitle(tela.getString(R.string.despesas_cupom_anexado)).setView(foto).setPositiveButton(tela.getString(R.string.despesas_fechar), null).show();
                }).addOnFailureListener(tela, e -> {
                    if (dialogo.isShowing()) { dialogo.dismiss(); tela.erro(e); }
                });
    }
}
