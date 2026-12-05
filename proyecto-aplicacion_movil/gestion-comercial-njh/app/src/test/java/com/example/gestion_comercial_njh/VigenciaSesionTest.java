package com.example.gestion_comercial_njh;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class VigenciaSesionTest {
    @Test public void venceTrasQuinceMinutosSinInteraccion() {
        long ultimoUso = 50_000;
        assertEquals(1, VigenciaSesion.restante(ultimoUso, ultimoUso + 899_999));
        assertEquals(0, VigenciaSesion.restante(ultimoUso, ultimoUso + 900_000));
        assertEquals(900_000, VigenciaSesion.restante(ultimoUso + 900_001, ultimoUso + 900_001));
    }

    @Test public void atrasarElRelojNoProrrogaLaSesion() {
        assertEquals(0, VigenciaSesion.restante(50_000, 49_999));
    }
}
