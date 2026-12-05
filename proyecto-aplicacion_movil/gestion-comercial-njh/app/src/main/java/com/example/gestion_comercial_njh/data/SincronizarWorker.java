package com.example.gestion_comercial_njh.data;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import com.example.gestion_comercial_njh.BuildConfig;
import java.io.IOException;

public final class SincronizarWorker extends Worker {
    public static final String TAG = "inventario-sincronizacion";

    public SincronizarWorker(@NonNull Context context, @NonNull WorkerParameters params) { super(context, params); }

    public static void programar(Context context, String uid) {
        if (uid == null) return;
        var restricciones = new Constraints.Builder();
        if (!BuildConfig.MODO_LOCAL) restricciones.setRequiredNetworkType(NetworkType.CONNECTED);
        OneTimeWorkRequest trabajo = new OneTimeWorkRequest.Builder(SincronizarWorker.class)
                .setInputData(new Data.Builder().putString("uid", uid).build())
                .setConstraints(restricciones.build())
                .addTag(TAG).build();
        WorkManager.getInstance(context).enqueueUniqueWork(TAG + ":" + uid, ExistingWorkPolicy.APPEND_OR_REPLACE, trabajo);
    }

    @NonNull @Override public Result doWork() {
        String uid = getInputData().getString("uid");
        InventarioRepository repository = new InventarioRepository(getApplicationContext());
        if (uid == null || !uid.equals(repository.uid())) return Result.success();
        try {
            return repository.sincronizar(uid, null) ? Result.retry() : Result.success();
        } catch (IOException e) {
            return Result.retry();
        } catch (InventarioRepository.Fallo e) {
            return (e.estado == 0 || e.estado == 429 || e.estado >= 500) ? Result.retry() : Result.success();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.failure();
        }
    }
}
