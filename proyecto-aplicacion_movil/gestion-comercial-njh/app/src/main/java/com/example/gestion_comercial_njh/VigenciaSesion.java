package com.example.gestion_comercial_njh;

import java.util.concurrent.TimeUnit;

final class VigenciaSesion {
    static final long LIMITE_MS = TimeUnit.MINUTES.toMillis(15);

    private VigenciaSesion() {}

    static long restante(long ultimoUso, long ahora) {
        if (ahora < ultimoUso) return 0;
        return Math.max(0, LIMITE_MS - (ahora - ultimoUso));
    }
}
