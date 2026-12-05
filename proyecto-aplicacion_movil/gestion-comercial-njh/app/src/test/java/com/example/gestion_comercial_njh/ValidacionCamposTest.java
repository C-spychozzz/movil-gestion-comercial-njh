package com.example.gestion_comercial_njh;

import org.junit.Test;

import static org.junit.Assert.*;

public class ValidacionCamposTest {
    @Test public void limitaElPrecioReferencialACuatroDigitosEnteros() {
        assertTrue(ValidacionCampos.precioReferencial("9999.99"));
        assertTrue(ValidacionCampos.precioReferencial("1200,50"));
        assertFalse(ValidacionCampos.precioReferencial("10000"));
        assertFalse(ValidacionCampos.precioReferencial("1.001"));
        assertFalse(ValidacionCampos.precioReferencial("１２"));
    }

    @Test public void normalizaAcentosYConservaLaRestriccionDelCampo() {
        String nombre = ValidacionCampos.normalizar("  Papeleri\u0301a D’Ávila  ");
        assertEquals("Papelería D’Ávila", nombre);
        assertTrue(ValidacionCampos.texto(nombre, 150));
        assertFalse(ValidacionCampos.texto("Tienda\uD83C\uDF1F", 150));
        assertFalse(ValidacionCampos.texto(ValidacionCampos.normalizar("\tTienda"), 150));
        assertTrue(ValidacionCampos.direccion("Av. Perú 140-B"));
        assertFalse(ValidacionCampos.direccion(".."));
        assertFalse(ValidacionCampos.direccion("Calle / 13"));
    }

    @Test public void aplicaFormatoYRangoSegunElTipo() {
        assertTrue(ValidacionCampos.sku("LPZ-01_2"));
        assertFalse(ValidacionCampos.sku("Lápiz 1"));
        assertTrue(ValidacionCampos.decimal("12.50", 16, 2));
        assertFalse(ValidacionCampos.decimal("012.50", 16, 2));
        assertFalse(ValidacionCampos.decimal("１２", 16, 2));
        assertNull(ValidacionCampos.coordenada("-90.000001", 90));
        assertNotNull(ValidacionCampos.coordenada("-90.000000", 90));
        assertTrue(ValidacionCampos.atributo("2028-02-29", "FECHA"));
        assertFalse(ValidacionCampos.atributo("2026-02-29", "FECHA"));
        assertFalse(ValidacionCampos.atributo("2147483648", "ENTERO"));
    }
}
