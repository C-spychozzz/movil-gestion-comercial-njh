# AndroidJUnitRunner usa Trace desde el APK instrumentado.
-keep class androidx.tracing.Trace {
    public static *;
}

# El iterador de Espresso hereda de esta clase del APK objetivo.
-keep class kotlin.collections.AbstractIterator {
    *;
}
