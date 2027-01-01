// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//
// 3.0, parte 3, tarea 3.5, paso 2: cuánto baja la pila en las entradas del puente donde no hay JVM: arm64 y armv7 con qemu. Lo abre
// scripts/nucleo/pila-puente.sh.
//
// Carga el núcleo compilado con la feature `canario` y le da un JNIEnv de mentira con lo justo: arrays que son memoria de aquí y
// RegisterNatives, que apunta los métodos. Las entradas son las de verdad, y las mide el mismo `NucleoPila` que en ART
// (nucleo/src/canario/medida_pila.rs). Lo que baja Android dentro de cada llamada de JNI no está aquí: eso se mide en ART.
// Una función de JNI que falte cierra el programa y dice su número. Los datos son inventados.
#include <dlfcn.h>
#include <jni.h>
#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

typedef struct {
    jsize n;
    int ancho;
    char *datos;
} Array;

static JNIEnv env_;
static JavaVM vm_;
static struct {
    char nombre[64];
    void *f;
} metodos[128];
static int cuantos, pendiente, refs;

#define MAL(...) (fprintf(stderr, __VA_ARGS__), exit(1))

static Array *array(jsize n, int ancho) {
    Array *a = malloc(sizeof *a);
    a->n = n;
    a->ancho = ancho;
    a->datos = calloc((size_t)n + 1, (size_t)ancho);
    return a;
}
static jbyteArray bytes(int desde, jsize n) {
    Array *a = array(n, 1);
    for (jsize i = 0; i < n; i++) a->datos[i] = (char)(desde + i);
    return (jbyteArray)a;
}
static jbyteArray texto(const char *t) {
    Array *a = array((jsize)strlen(t), 1);
    memcpy(a->datos, t, strlen(t));
    return (jbyteArray)a;
}
static jcharArray letras(const char *t) {
    Array *a = array((jsize)strlen(t), 2);
    for (jsize i = 0; i < a->n; i++) ((jchar *)a->datos)[i] = (jchar)t[i];
    return (jcharArray)a;
}

static jint get_version(JNIEnv *e) { (void)e; return JNI_VERSION_1_6; }
static jclass find_class(JNIEnv *e, const char *n) { (void)e; (void)n; return (jclass)array(0, 1); }
static jobject nueva_ref(JNIEnv *e, jobject o) { (void)e; refs++; return o; }
static void suelta_ref(JNIEnv *e, jobject o) { (void)e; (void)o; refs--; }
static jint marco(JNIEnv *e, jint n) { (void)e; (void)n; return 0; }
static jobject fin_de_marco(JNIEnv *e, jobject o) { (void)e; return o; }
static jboolean hay_excepcion(JNIEnv *e) { (void)e; return (jboolean)pendiente; }
static jthrowable excepcion(JNIEnv *e) { (void)e; return NULL; }
static void sin_excepcion(JNIEnv *e) { (void)e; pendiente = 0; }
static jmethodID metodo(JNIEnv *e, jclass c, const char *n, const char *f) { (void)e; (void)c; (void)n; (void)f; return (jmethodID)&pendiente; }
static jboolean la_misma(JNIEnv *e, jobject a, jobject b) { (void)e; return a == b; }
static jboolean es_de(JNIEnv *e, jobject a, jclass b) { (void)e; (void)a; (void)b; return JNI_TRUE; }
static jboolean es_clase(JNIEnv *e, jclass a, jclass b) { (void)e; (void)a; (void)b; return JNI_TRUE; }
static jobject objeto(JNIEnv *e, jclass c, jmethodID m, const jvalue *v) { (void)e; (void)c; (void)m; MAL("El núcleo lanza el código %d\n", v->i); }
static jobject llama(JNIEnv *e, jobject o, jmethodID m, const jvalue *v) { (void)e; (void)m; (void)v; return o; }
static jstring cadena(JNIEnv *e, const char *t) { (void)e; return (jstring)texto(t); }
static jsize largo(JNIEnv *e, jarray a) { (void)e; return ((Array *)a)->n; }
static jbyteArray nuevo_array(JNIEnv *e, jsize n) { (void)e; return (jbyteArray)array(n, 1); }
static jcharArray nuevo_array_c(JNIEnv *e, jsize n) { (void)e; return (jcharArray)array(n, 2); }
static jlongArray nuevo_array_j(JNIEnv *e, jsize n) { (void)e; return (jlongArray)array(n, 8); }
static void lee(jarray a, jsize en, jsize n, void *d) {
    Array *x = (Array *)a;
    if (en < 0 || n < 0 || en > x->n - n) MAL("fuera del array\n");
    memcpy(d, x->datos + (size_t)en * (size_t)x->ancho, (size_t)n * (size_t)x->ancho);
}
static void escribe(jarray a, jsize en, jsize n, const void *d) {
    Array *x = (Array *)a;
    if (en < 0 || n < 0 || en > x->n - n) MAL("fuera del array\n");
    memcpy(x->datos + (size_t)en * (size_t)x->ancho, d, (size_t)n * (size_t)x->ancho);
}
static void lee_b(JNIEnv *e, jbyteArray a, jsize en, jsize n, jbyte *d) { (void)e; lee(a, en, n, d); }
static void lee_c(JNIEnv *e, jcharArray a, jsize en, jsize n, jchar *d) { (void)e; lee(a, en, n, d); }
static void lee_i(JNIEnv *e, jintArray a, jsize en, jsize n, jint *d) { (void)e; lee(a, en, n, d); }
static void lee_j(JNIEnv *e, jlongArray a, jsize en, jsize n, jlong *d) { (void)e; lee(a, en, n, d); }
static void escribe_b(JNIEnv *e, jbyteArray a, jsize en, jsize n, const jbyte *d) { (void)e; escribe(a, en, n, d); }
static void escribe_i(JNIEnv *e, jintArray a, jsize en, jsize n, const jint *d) { (void)e; escribe(a, en, n, d); }
static void escribe_c(JNIEnv *e, jcharArray a, jsize en, jsize n, const jchar *d) { (void)e; escribe(a, en, n, d); }
static void escribe_j(JNIEnv *e, jlongArray a, jsize en, jsize n, const jlong *d) { (void)e; escribe(a, en, n, d); }
static jint registra(JNIEnv *e, jclass c, const JNINativeMethod *m, jint n) {
    (void)e; (void)c;
    for (jint i = 0; i < n; i++, cuantos++) {
        if (cuantos == 128) MAL("demasiados métodos\n");
        snprintf(metodos[cuantos].nombre, sizeof metodos[0].nombre, "%s", m[i].name);
        metodos[cuantos].f = m[i].fnPtr;
    }
    return 0;
}
static jint da_vm(JNIEnv *e, JavaVM **v) { (void)e; *v = &vm_; return 0; }
static jobjectRefType tipo_de_ref(JNIEnv *e, jobject o) { (void)e; (void)o; return JNILocalRefType; }
static jint da_env(JavaVM *v, void **e, jint version) { (void)v; (void)version; *e = &env_; return JNI_OK; }

#define F(n) static void falta##n(void) { MAL("falta la función %d de JNI\n", n); }
#define DIEZ(M, d) M(d##0) M(d##1) M(d##2) M(d##3) M(d##4) M(d##5) M(d##6) M(d##7) M(d##8) M(d##9)
#define TODAS(M) M(4) M(5) M(6) M(7) M(8) M(9) DIEZ(M, 1) DIEZ(M, 2) DIEZ(M, 3) DIEZ(M, 4) DIEZ(M, 5) DIEZ(M, 6) DIEZ(M, 7) DIEZ(M, 8) \
    DIEZ(M, 9) DIEZ(M, 10) DIEZ(M, 11) DIEZ(M, 12) DIEZ(M, 13) DIEZ(M, 14) DIEZ(M, 15) DIEZ(M, 16) DIEZ(M, 17) DIEZ(M, 18) DIEZ(M, 19) \
    DIEZ(M, 20) DIEZ(M, 21) DIEZ(M, 22) M(230) M(231) M(232)
TODAS(F)

static void *de(const char *n) {
    for (int i = 0; i < cuantos; i++) if (!strcmp(metodos[i].nombre, n)) return metodos[i].f;
    MAL("el núcleo no registra %s\n", n);
}

#define ANTES 3
#define VECES 5
static jclass clase;
typedef void (*Nada)(JNIEnv *, jclass);
typedef jint (*Leer)(JNIEnv *, jclass, jboolean);
typedef jbyteArray (*Dada)(JNIEnv *, jclass);
static Nada pintar;
static Leer leer;
/// La entrada `n`, dentro de MIDE: así cuenta `CryptoInventarioTest` las que se miden. Buscarla baja muy poco.
#define LA(tipo, n) ((tipo)de(n))
/// Las tres llamadas, seguidas y desde la misma función, como en PilaDelPuente.kt. `prepara` y `despues` no cuentan; `id` es de ellos.
#define MIDE(nombre, prepara, llama, despues) do { \
        int menos = 1 << 30, mas = 0, todo = 0; \
        for (int vez = 0; vez < ANTES + VECES; vez++) { \
            prepara; \
            pintar(&env_, clase); \
            llama; \
            int baja = leer(&env_, clase, JNI_FALSE), sin_filtro = leer(&env_, clase, JNI_TRUE); \
            despues; \
            if (vez < ANTES) continue; \
            if (baja < menos) menos = baja; \
            if (baja > mas) mas = baja; \
            if (sin_filtro > todo) todo = sin_filtro; \
        } \
        printf("%s: %d a %d; sin filtro, %d\n", nombre, menos, mas, todo); \
    } while (0)
#define MIDE_EN(que, cual, prepara, llama, despues) do { \
        char nombre_[96]; \
        snprintf(nombre_, sizeof nombre_, "%s, %s", que, cual); \
        MIDE(nombre_, prepara, llama, despues); \
    } while (0)

#define E JNIEnv *, jclass
typedef jbyteArray B;
typedef B (*De1)(E, B);
typedef B (*De2)(E, B, B);
typedef B (*De3)(E, B, B, B);
typedef B (*DeId)(E, jlong);
typedef B (*DeIdB)(E, jlong, B);
typedef B (*DeIdBB)(E, jlong, B, B);
typedef B (*DeIdC)(E, jlong, jcharArray);
typedef B (*DeCB)(E, jcharArray, B);
typedef B (*DeC)(E, jcharArray);
typedef B (*DeIdId)(E, jlong, jlong);
typedef B (*Cerrar)(E, jlong, jlong, B);
typedef B (*Resumen)(E, jint, B);
typedef B (*Argon)(E, jcharArray, jint, B, jint, jint, jint, jlong, jint);
typedef B (*ArgonCrudo)(E, B, B, B, B, jint, jint, jint, jint);
typedef B (*Scrypt)(E, B, B, jlong, jint, jint, jint);
typedef B (*Pbkdf2)(E, jint, B, B, jint, jint);
typedef B (*TextoCifrar)(E, B, jint, jcharArray, B, jint, jint, jint, jint, jlong, B, B);
typedef B (*TextoAbrir)(E, jcharArray, jint, jcharArray, B, jlong);
typedef B (*SellarDatos)(E, B, jlongArray, B, B, B, B);
typedef B (*AbrirDatos)(E, B, jlongArray, B, B, B, jintArray);
typedef jlong (*Flujo)(E, B, jint, jcharArray, B, jlong);
typedef jlong (*Nuevo)(E);
typedef jlong (*NuevoDe)(E, B);
typedef void (*Datos)(E, jlong, B, jint);
typedef jboolean (*Comprobar)(E, B, B, B, B);
typedef jlong (*Identidad)(E, B, B, B);
typedef void (*Soltar)(E, jlong);
typedef B (*Cifrar)(E, jboolean, jlong, jcharArray, B, B, B);
typedef jlong (*NuevoCifrar)(E, B, B, B, B, B, B);
typedef jlong (*NuevoAbrir)(E, jlong, B);
typedef jint (*Lote)(E, jlong, B, jint, jboolean, B);
typedef B (*Aead)(E, jint, jboolean, B, B, B, B);
typedef B (*Envolver)(E, jcharArray, jint, B, jlong, jlongArray, B, B, B, B);
typedef B (*AbrirClave)(E, jcharArray, B, jlong, jlongArray, B, B, B);
typedef jlong (*Crear)(E, jlong, jcharArray, jlong, jintArray, jlong, B);
typedef jlong (*ConMaestra)(E, jlong, B, jcharArray, jlong, jintArray, jlong, jlong, jlongArray);
typedef jlong (*ConClave)(E, jlong, B, B, jlong, jlong, jlongArray);
typedef jlong (*Importar)(E, jlong, B, jcharArray, jlong, jintArray, jlong, jboolean, jboolean, jlongArray);
typedef void (*IdId)(E, jlong, jlong);
typedef void (*Bloquear)(E, jlong, jboolean);
typedef jlongArray (*Estado)(E, jlong);
typedef jboolean (*ComprobarMaestra)(E, jlong, jcharArray, jlong);
typedef B (*NombreConMaestra)(E, B, jcharArray, jlong);
typedef B (*CambiarMaestra)(E, jlong, jcharArray, jlong, jintArray, jlong, jlongArray);
typedef jboolean (*EsLoGuardado)(E, jlong, B);
typedef B (*Cambiar)(E, jlong, jint, B, jlong, jlongArray);
typedef jcharArray (*Lista)(E, jlong, jlongArray);
typedef B (*Reemplazar)(E, jlong, jlong, B, jlong, jlongArray);
#undef E

static B de_base64url(B token, int salta) {
    static const char abc[] = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
    Array *t = (Array *)token, *a = array((t->n - salta) * 3 / 4, 1);
    unsigned acumulado = 0;
    int bits = 0, n = 0;
    for (jsize i = salta; i < t->n; i++) {
        const char *p = memchr(abc, t->datos[i], 64);
        if (!p) MAL("no es Base64\n");
        acumulado = acumulado << 6 | (unsigned)(p - abc);
        if ((bits += 6) >= 8) a->datos[n++] = (char)(acumulado >> (bits -= 8));
    }
    a->n = n;
    return (B)a;
}
static jcharArray en_letras(B b) {
    Array *x = (Array *)b, *a = array(x->n, 2);
    for (jsize i = 0; i < x->n; i++) ((jchar *)a->datos)[i] = (jchar)(unsigned char)x->datos[i];
    return (jcharArray)a;
}
static void iguales(B a, B b, jsize n) {
    if (((Array *)a)->n < n || memcmp(((Array *)a)->datos, ((Array *)b)->datos, (size_t)n)) MAL("no sale lo que había\n");
}

#define MONTON 262144
#define REGISTRO 65536
/// Lo que crece un registro al sellarlo: una etiqueta de 16 bytes, o las tres de la cascada.
#define ETIQUETAS 48
static JNIEnv *e = &env_;
static B clave, nonce, sal, vacio, poco;
static jcharArray frase;

static void primitivas(void) {
    char que[64];
    MIDE("Versión", , LA(Nada, "version")(e, clase), );
    // R74: no cuenta para la `ZONA` de `borrar_pila`. Solo usa vectores públicos y no borra.
    MIDE("Autoprueba, que no borra", , LA(Nada, "autoprueba")(e, clase), );
    B largo = bytes(0, 100 << 10);
    for (int alg = 1; alg <= 6; alg++) {
        snprintf(que, sizeof que, "Resumen %d", alg);
        MIDE(que, , LA(Resumen, "resumen")(e, clase, alg, largo), );
    }
    MIDE("SHA-1 de una contraseña", , LA(DeC, "sha1HexContrasena")(e, clase, frase), );
    for (int alg = 1; alg <= 6; alg++) {
        B sellado = NULL;
        snprintf(que, sizeof que, "Cifrado %d", alg);
        MIDE_EN(que, "cifrar", , sellado = LA(Aead, "aead")(e, clase, alg, JNI_TRUE, clave, nonce, vacio, poco), );
        MIDE_EN(que, "abrir", , LA(Aead, "aead")(e, clase, alg, JNI_FALSE, clave, nonce, vacio, sellado), );
    }
    MIDE("Argon2id", , LA(Argon, "argon2id")(e, clase, frase, 1, sal, 1024, 1, 1, MONTON, 32), );
    MIDE("Argon2id en crudo", , LA(ArgonCrudo, "argon2idCrudo")(e, clase, clave, sal, vacio, vacio, 1024, 1, 1, 32), );
    MIDE("scrypt", , LA(Scrypt, "scrypt")(e, clase, clave, sal, 16, 8, 1, 32), );
    MIDE("PBKDF2 con SHA-256", , LA(Pbkdf2, "pbkdf2")(e, clase, 2, clave, sal, 2, 64), );
    MIDE("PBKDF2 con SHA-512", , LA(Pbkdf2, "pbkdf2")(e, clase, 3, clave, sal, 2, 64), );
}

static void boveda(void) {
    B formato = texto("seguridad-vault"), sal_texto = texto("c2FsIGludmVudGFkYS4uLg=="), datos = texto("{\"entries\":[]}");
    Array *a = array(6, 8);
    memcpy(a->datos, (jlong[]){4, 1024, 1, 1, 3, 1790000000000}, 48);
    jlongArray campos = (jlongArray)a;
    jintArray version = (jintArray)array(1, 4);
    B envuelta = NULL, sellados = NULL, abierto = NULL;
    MIDE("Bóveda, envolver su clave", , envuelta = LA(Envolver, "bovedaEnvolverClave")(e, clase, frase, 1, sal, MONTON, campos, formato, sal_texto, clave, nonce), );
    MIDE("Bóveda, abrir su clave", , abierto = LA(AbrirClave, "bovedaAbrirClave")(e, clase, frase, sal, MONTON, campos, formato, sal_texto, envuelta), );
    iguales(abierto, clave, 32);
    MIDE("Bóveda, sellar sus datos", , sellados = LA(SellarDatos, "bovedaSellarDatos")(e, clase, clave, campos, formato, sal_texto, datos, nonce), );
    MIDE("Bóveda, abrir sus datos", , abierto = LA(AbrirDatos, "bovedaAbrirDatos")(e, clase, clave, campos, formato, sal_texto, sellados, version), );
    iguales(abierto, datos, ((Array *)datos)->n);
}

static void textos(void) {
    B claro = texto("Un texto inventado"), token = NULL, sale = NULL;
    jcharArray leido = NULL;
    char que[64];
    for (int alg = 1; alg <= 6; alg++) {
        snprintf(que, sizeof que, "Texto con el cifrado %d", alg);
        MIDE_EN(que, "cifrar", , token = LA(TextoCifrar, "textoCifrar")(e, clase, claro, 1, NULL, clave, alg, 0, 0, 0, MONTON, sal, nonce), );
        leido = en_letras(token);
        MIDE_EN(que, "abrir", , sale = LA(TextoAbrir, "textoAbrir")(e, clase, leido, 1, NULL, clave, MONTON), );
        iguales(sale, claro, 18);
    }
    MIDE("Texto con contraseña, cifrar", , token = LA(TextoCifrar, "textoCifrar")(e, clase, claro, 0, frase, NULL, 1, 1024, 1, 1, MONTON, sal, nonce), );
    leido = en_letras(token);
    MIDE("Texto con contraseña, abrir", , sale = LA(TextoAbrir, "textoAbrir")(e, clase, leido, 0, frase, NULL, MONTON), );
    iguales(sale, claro, 18);
}

/// Un registro entero en cada llamada: al cifrar con `cifra` y al abrirlos después con `abre`.
static void lotes(const char *que, jlong cifra, jlong abre) {
    B registro = bytes(7, REGISTRO), vuelta = bytes(0, REGISTRO), sellados[ANTES + VECES];
    jint largos[ANTES + VECES];
    for (int i = 0; i < ANTES + VECES; i++) sellados[i] = bytes(0, REGISTRO + ETIQUETAS);
    MIDE_EN(que, "cifrar un lote", , largos[vez] = LA(Lote, "flujoLote")(e, clase, cifra, registro, REGISTRO, JNI_FALSE, sellados[vez]), );
    MIDE_EN(que, "abrir un lote", , LA(Lote, "flujoLote")(e, clase, abre, sellados[vez], largos[vez], JNI_FALSE, vuelta), );
    iguales(vuelta, registro, REGISTRO);
}

/// Un `.sgenc` con archivo de clave (`tipo` 1) o con contraseña (0).
static void archivos(const char *que, int alg, int tipo) {
    // La cabecera de un `.sgenc` de la 1.3.0; su quinto byte es el cifrado, y el sexto, el secreto.
    B cabecera = de_base64url(texto(tipo ? "U0cBAgMDAAAAAAAAoKGio6SlpqeoqaqrrK2ur7CxsrO0tbYA" : "U0cBAgIBAAAEAAEBcHFyc3R1dnd4eXp7fH1-f4CBgoOEhYYA"), 0);
    ((Array *)cabecera)->n = 35;
    ((Array *)cabecera)->datos[4] = (char)alg;
    jcharArray contrasena = tipo ? NULL : frase;
    B de_archivo = tipo ? clave : NULL, doc = texto("doc.pdf"), sale = NULL;
    Flujo nuevo = (Flujo)de("flujoNuevoCifrar"), abrir = (Flujo)de("flujoNuevoAbrir");
    Soltar soltar = (Soltar)de("flujoSoltar");
    DeIdB nombre = (DeIdB)de("flujoNombre");
    jlong id = 0;
    MIDE_EN(que, "nuevo", , id = LA(Flujo, "flujoNuevoCifrar")(e, clase, cabecera, tipo, contrasena, de_archivo, MONTON), soltar(e, clase, id));
    MIDE_EN(que, "empezar a abrir", , id = LA(Flujo, "flujoNuevoAbrir")(e, clase, cabecera, tipo, contrasena, de_archivo, MONTON), soltar(e, clase, id));
    jlong cifra = nuevo(e, clase, cabecera, tipo, contrasena, de_archivo, MONTON), abre = abrir(e, clase, cabecera, tipo, contrasena, de_archivo, MONTON);
    B sellado = nombre(e, clase, cifra, doc);
    MIDE_EN(que, "cifrar el nombre", id = nuevo(e, clase, cabecera, tipo, contrasena, de_archivo, MONTON), LA(DeIdB, "flujoNombre")(e, clase, id, doc), soltar(e, clase, id));
    MIDE_EN(que, "abrir el nombre", id = abrir(e, clase, cabecera, tipo, contrasena, de_archivo, MONTON), sale = LA(DeIdB, "flujoNombre")(e, clase, id, sellado), soltar(e, clase, id));
    iguales(sale, doc, 7);
    nombre(e, clase, abre, sellado);
    lotes(que, cifra, abre);
    MIDE_EN(que, "soltar", id = nuevo(e, clase, cabecera, tipo, contrasena, de_archivo, MONTON), LA(Soltar, "flujoSoltar")(e, clase, id), );
    soltar(e, clase, cifra);
    soltar(e, clase, abre);
}

typedef struct {
    jlong id;
    B ed, kem;
} Alguien;
static Alguien alguien(int desde) {
    Alguien a = {0, bytes(0, 32), bytes(0, 1216)};
    a.id = ((Identidad)de("identidadNueva"))(e, clase, bytes(desde, 32), a.ed, a.kem);
    return a;
}

static jlong con_datos(jlong id, B datos) {
    ((Datos)de("firmaArchivoDatos"))(e, clase, id, datos, REGISTRO);
    return id;
}

static void firmas(Alguien yo) {
    B ed = bytes(0, 32), kem = bytes(0, 1216), sale = NULL;
    Identidad nueva = (Identidad)de("identidadNueva");
    Soltar soltar = (Soltar)de("identidadSoltar"), soltar_archivo = (Soltar)de("firmaArchivoSoltar");
    jlong id = 0;
    MIDE("Identidad nueva", , id = LA(Identidad, "identidadNueva")(e, clase, clave, ed, kem), soltar(e, clase, id));
    MIDE("Identidad, soltar", id = nueva(e, clase, clave, ed, kem), LA(Soltar, "identidadSoltar")(e, clase, id), );
    Array *a = array(18, 1);
    memcpy(a->datos, "seguridad-card-v1", 18);
    B etiqueta = (B)a, firma = NULL, nombre = texto("Ana"), tarjeta = NULL, firmado = NULL;
    jboolean bien = JNI_FALSE;
    MIDE("Identidad, firmar", , firma = LA(DeIdBB, "identidadFirmar")(e, clase, yo.id, etiqueta, poco), );
    MIDE("Comprobar una firma", , bien = LA(Comprobar, "firmaVerificar")(e, clase, yo.ed, etiqueta, poco, firma), );
    if (!bien) MAL("la firma no vale\n");
    MIDE("Tarjeta, escribir", , tarjeta = LA(DeIdB, "tarjetaEscribir")(e, clase, yo.id, nombre), );
    MIDE("Tarjeta, leer", , sale = LA(De3, "tarjetaLeer")(e, clase, tarjeta, ed, kem), );
    iguales(sale, nombre, 3);
    MIDE("Tarjeta, su nombre", , LA(De1, "tarjetaNombre")(e, clase, nombre), );
    MIDE("Huella", , LA(De2, "huella")(e, clase, yo.ed, yo.kem), );
    jcharArray claro = letras("Un texto inventado");
    MIDE("Texto, firmar", , firmado = LA(DeIdC, "textoFirmar")(e, clase, yo.id, claro), );
    jcharArray leido = en_letras(firmado);
    MIDE("Texto, comprobar su firma", , sale = LA(DeCB, "textoVerificar")(e, clase, leido, ed), );
    iguales(sale, texto("Un texto inventado"), 18);

    B datos = bytes(0, REGISTRO), sgsig = NULL;
    Nuevo nuevo = (Nuevo)de("firmaArchivoNueva");
    NuevoDe comprobar = (NuevoDe)de("firmaArchivoNuevaVerificar");
    MIDE("Archivo firmado, nuevo", , id = LA(Nuevo, "firmaArchivoNueva")(e, clase), soltar_archivo(e, clase, id));
    MIDE("Archivo firmado, sus datos", id = nuevo(e, clase), LA(Datos, "firmaArchivoDatos")(e, clase, id, datos, REGISTRO), soltar_archivo(e, clase, id));
    MIDE("Archivo firmado, firmar", id = con_datos(nuevo(e, clase), datos), sgsig = LA(DeIdId, "firmaArchivoFirmar")(e, clase, id, yo.id), soltar_archivo(e, clase, id));
    MIDE("Archivo firmado, empezar a comprobar", , id = LA(NuevoDe, "firmaArchivoNuevaVerificar")(e, clase, sgsig), soltar_archivo(e, clase, id));
    MIDE("Archivo firmado, comprobar", id = con_datos(comprobar(e, clase, sgsig), datos), sale = LA(DeId, "firmaArchivoVerificar")(e, clase, id), soltar_archivo(e, clase, id));
    iguales(sale, yo.ed, 32);
    MIDE("Archivo firmado, soltar", id = con_datos(nuevo(e, clase), datos), LA(Soltar, "firmaArchivoSoltar")(e, clase, id), );
}

static void mensajes(Alguien yo, Alguien ana) {
    jcharArray claro = letras("Un texto inventado");
    B token = NULL, firmante = bytes(0, 33), ikm = bytes(0x40, 64), sale = NULL;
    MIDE("Mensaje, cifrar", , token = LA(Cifrar, "mensajeCifrar")(e, clase, JNI_TRUE, yo.id, claro, ana.ed, ana.kem, ikm), );
    B mensaje = de_base64url(token, 5);
    MIDE("Mensaje, abrir", , sale = LA(DeIdBB, "mensajeAbrir")(e, clase, ana.id, mensaje, firmante), );
    iguales(sale, texto("Un texto inventado"), 18);
}

/// Un archivo para un contacto con un solo lote, el último: solo falta cerrarlo.
static jlong al_final(jlong id, B nombre, B datos, jint n, B sale) {
    ((DeIdB)de("contactoNombre"))(e, clase, id, nombre);
    ((Lote)de("flujoLote"))(e, clase, id, datos, n, JNI_TRUE, sale);
    return id;
}

static void contacto(Alguien yo, Alguien ana) {
    static const char que[] = "Archivo para un contacto";
    B ikm = bytes(0x40, 64), prefijo = bytes(0x20, 7), cabeza = bytes(0, 1132), doc = texto("doc.pdf"), final = NULL;
    NuevoCifrar nuevo = (NuevoCifrar)de("contactoNuevoCifrar");
    NuevoAbrir abrir = (NuevoAbrir)de("contactoNuevoAbrir");
    Soltar soltar = (Soltar)de("contactoSoltar");
    DeIdB nombre = (DeIdB)de("contactoNombre");
    jlong id = 0;
    MIDE_EN(que, "nuevo", , id = LA(NuevoCifrar, "contactoNuevoCifrar")(e, clase, ana.ed, ana.kem, yo.ed, ikm, prefijo, cabeza), soltar(e, clase, id));
    MIDE_EN(que, "empezar a abrir", , id = LA(NuevoAbrir, "contactoNuevoAbrir")(e, clase, ana.id, cabeza), soltar(e, clase, id));
    jlong cifra = nuevo(e, clase, ana.ed, ana.kem, yo.ed, ikm, prefijo, cabeza), abre = abrir(e, clase, ana.id, cabeza);
    B sellado = nombre(e, clase, cifra, doc);
    MIDE_EN(que, "cifrar el nombre", id = nuevo(e, clase, ana.ed, ana.kem, yo.ed, ikm, prefijo, cabeza), LA(DeIdB, "contactoNombre")(e, clase, id, doc), soltar(e, clase, id));
    MIDE_EN(que, "abrir el nombre", id = abrir(e, clase, ana.id, cabeza), LA(DeIdB, "contactoNombre")(e, clase, id, sellado), soltar(e, clase, id));
    nombre(e, clase, abre, sellado);
    lotes(que, cifra, abre);
    B lote = bytes(0, 16 + ETIQUETAS), claro = bytes(0, 16 + ETIQUETAS);
    MIDE_EN(que, "cerrarlo", id = al_final(nuevo(e, clase, ana.ed, ana.kem, yo.ed, ikm, prefijo, cabeza), doc, poco, 16, lote), final = LA(Cerrar, "contactoCerrar")(e, clase, id, yo.id, vacio), soltar(e, clase, id));
    MIDE_EN(que, "comprobar el final", id = al_final(abrir(e, clase, ana.id, cabeza), sellado, lote, 32, claro), LA(Cerrar, "contactoCerrar")(e, clase, id, 0, final), soltar(e, clase, id));
    iguales(claro, poco, 16);
    MIDE_EN(que, "soltar", id = nuevo(e, clase, ana.ed, ana.kem, yo.ed, ikm, prefijo, cabeza), LA(Soltar, "contactoSoltar")(e, clase, id), );
    soltar(e, clase, cifra);
    soltar(e, clase, abre);
}

/// Un bloque de una parte, con ese texto en UTF-16LE.
static B bloque_de(const char *t) {
    Array *a = array(8 + 2 * (jsize)strlen(t), 1);
    a->datos[0] = 1;
    a->datos[4] = (char)(2 * strlen(t));
    for (size_t i = 0; t[i]; i++) a->datos[8 + 2 * i] = t[i];
    return (B)a;
}

#define DATOS(titulo) "{\"entries\":[{\"id\":\"a\",\"type\":\"LOGIN\",\"title\":\"" titulo "\",\"password\":\"inventada\",\"createdAt\":1,\"updatedAt\":1," \
    "\"attachments\":[{\"id\":\"0123456789abcdef0123456789abcdef\",\"name\":\"foto\",\"size\":3,\"sha256\":\"abababababababababababababababababababababababababababababababab\"," \
    "\"key\":\"AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=\"}]},{\"id\":\"b\",\"type\":\"NOTE\",\"title\":\"dos\",\"notes\":\"nota\",\"createdAt\":1," \
    "\"updatedAt\":1}],\"vaultTag\":\"0123456789abcdef0123456789abcdef\",\"name\":\"casa\"}"
static jintArray coste;
static jlongArray sucesos, resultado;
static B archivo;

static jlong reservada(void) { return ((Nuevo)de("sesionReservar"))(e, clase); }
static jlong creada(void) {
    jlong id = reservada();
    if (((Crear)de("sesionNuevaCreada"))(e, clase, id, frase, MONTON, coste, 1, bloque_de("casa")) != 1) MAL("no se crea\n");
    return id;
}
static jlong entregada(void) {
    jlong id = creada();
    ((DeIdId)de("sesionBorrador"))(e, clase, id, 1);
    return id;
}
static jlong abierta(void) {
    jlong id = reservada();
    jlong n = ((ConMaestra)de("sesionNuevaMaestra"))(e, clase, id, archivo, frase, MONTON, coste, 9, 9, sucesos);
    ((IdId)de("sesionDescartar"))(e, clase, id, n);
    return id;
}

/// La bóveda abierta (tarea 3.12), con dos entradas y un adjunto. Cada vez que algo la cambia o la acaba, es otra.
static void sesion(void) {
    Soltar soltar = (Soltar)de("sesionSoltar");
    coste = (jintArray)array(3, 4);
    memcpy(((Array *)coste)->datos, (jint[]){1024, 1, 1}, 12);
    sucesos = (jlongArray)array(6, 8);
    resultado = (jlongArray)array(2, 8);
    jlongArray revision = (jlongArray)array(1, 8);
    B nombre = bloque_de("casa"), entrada = bloque_de("a"), otros = texto(DATOS("otro")), clave_suya = NULL, sale = NULL;
    jcharArray otra = letras("otra maestra"), lista = NULL;
    jboolean bien = JNI_FALSE;
    jlong id = entregada(), otro = 0;
    ((IdId)de("sesionConfirmar"))(e, clase, id, 1);
    archivo = ((Reemplazar)de("reemplazarDatosTemporal"))(e, clase, id, 0, texto(DATOS("uno")), 9, resultado);
    if (!archivo) MAL("no hay archivo\n");
    soltar(e, clase, id);
    id = abierta();
    MIDE("Sesión, cabecera de un archivo", , LA(De1, "archivoCabecera")(e, clase, archivo), );
    MIDE("Sesión, reservar", , otro = LA(Nuevo, "sesionReservar")(e, clase), soltar(e, clase, otro));
    MIDE("Sesión, crear", otro = reservada(), LA(Crear, "sesionNuevaCreada")(e, clase, otro, frase, MONTON, coste, 1, nombre), soltar(e, clase, otro));
    MIDE("Sesión, abrir con la maestra", otro = reservada(), LA(ConMaestra, "sesionNuevaMaestra")(e, clase, otro, archivo, frase, MONTON, coste, 9, 9, sucesos), soltar(e, clase, otro));
    MIDE("Sesión, copiar la clave", , clave_suya = LA(DeId, "sesionCopiaClave")(e, clase, id), );
    MIDE("Sesión, abrir con la clave", otro = reservada(), LA(ConClave, "sesionNuevaClave")(e, clase, otro, archivo, clave_suya, 9, 9, sucesos), soltar(e, clase, otro));
    MIDE("Sesión, importar", otro = reservada(), LA(Importar, "sesionNuevaImportada")(e, clase, otro, archivo, frase, MONTON, coste, 9, JNI_TRUE, JNI_TRUE, sucesos), soltar(e, clase, otro));
    MIDE("Sesión, dar el borrador", otro = creada(), LA(DeIdId, "sesionBorrador")(e, clase, otro, 1), soltar(e, clase, otro));
    MIDE("Sesión, confirmar", otro = entregada(), LA(IdId, "sesionConfirmar")(e, clase, otro, 1), soltar(e, clase, otro));
    MIDE("Sesión, descartar", otro = entregada(), LA(IdId, "sesionDescartar")(e, clase, otro, 1), soltar(e, clase, otro));
    MIDE("Sesión, bloquear", otro = abierta(), LA(Bloquear, "sesionBloquear")(e, clase, otro, JNI_FALSE), soltar(e, clase, otro));
    MIDE("Sesión, soltar", otro = abierta(), LA(Soltar, "sesionSoltar")(e, clase, otro), );
    MIDE("Sesión, su estado", , LA(Estado, "sesionEstado")(e, clase, id), );
    MIDE("Sesión, sus textos", , LA(DeId, "sesionTextos")(e, clase, id), );
    MIDE("Sesión, comprobar la maestra", , bien = LA(ComprobarMaestra, "sesionComprobarMaestra")(e, clase, id, frase, MONTON), );
    if (!bien) MAL("no es su maestra\n");
    MIDE("Sesión, nombre con la maestra", , sale = LA(NombreConMaestra, "sesionNombreConMaestra")(e, clase, archivo, frase, MONTON), );
    iguales(sale, nombre, ((Array *)nombre)->n);
    MIDE("Sesión, cambiar la maestra", otro = abierta(), LA(CambiarMaestra, "sesionCambiarMaestra")(e, clase, otro, otra, MONTON, coste, 9, resultado), soltar(e, clase, otro));
    MIDE("Sesión, es lo guardado", , bien = LA(EsLoGuardado, "sesionEsLoGuardado")(e, clase, id, archivo), );
    if (!bien) MAL("no es lo guardado\n");
    MIDE("Sesión, sellar", , LA(DeId, "sesionSellar")(e, clase, id), );
    MIDE("Sesión, sus adjuntos", , LA(DeId, "sesionAdjuntos")(e, clase, id), );
    MIDE("Sesión, cambiar", otro = abierta(), sale = LA(Cambiar, "sesionCambiar")(e, clase, otro, 11, entrada, 50, resultado), soltar(e, clase, otro));
    if (!sale) MAL("no ha cambiado\n");
    MIDE("Sesión, la lista temporal", , lista = LA(Lista, "entradasParaKotlinTemporal")(e, clase, id, revision), );
    if (((Array *)lista)->n != (jsize)strlen(DATOS("uno"))) MAL("no es la lista\n");
    MIDE("Sesión, reemplazar los datos", otro = abierta(), sale = LA(Reemplazar, "reemplazarDatosTemporal")(e, clase, otro, 1, otros, 9, resultado), soltar(e, clase, otro));
    if (!sale) MAL("no ha cambiado\n");
    soltar(e, clase, id);
}

static void *medir(void *nada) {
    (void)nada;
    pintar = (Nada)de("pintar");
    leer = (Leer)de("leer");
    clave = bytes(0x80, 32);
    nonce = bytes(0x40, 12);
    sal = bytes(0x10, 16);
    vacio = bytes(0, 0);
    poco = bytes(0, 16);
    frase = letras("maestra inventada");
    // Las cuatro copias que deja cada una están en la pila, o no, y las veces que la zona no cabía: la primera línea de `borrados`.
    Leer quedan = (Leer)de("quedan");
    pintar(&env_, clase);
    ((Nada)de("dejarSinBorrar"))(e, clase);
    printf("Copias sin borrar: %d\n", quedan(e, clase, JNI_FALSE));
    pintar(&env_, clase);
    ((Nada)de("dejarYBorrar"))(e, clase);
    printf("Copias tras borrar: %d\n", quedan(e, clase, JNI_FALSE));
    MIDE("Control de 64 KiB", , LA(Nada, "fondo")(e, clase), );
    MIDE("Control disperso", , LA(Nada, "disperso")(e, clase), );
    MIDE("Entrada vacía", , LA(Nada, "vacia")(e, clase), );
    primitivas();
    boveda();
    textos();
    for (int alg = 1; alg <= 6; alg++) {
        char que[64];
        snprintf(que, sizeof que, "Archivo con el cifrado %d", alg);
        archivos(que, alg, 1);
    }
    archivos("Archivo con contraseña", 1, 0);
    Alguien yo = alguien(0), ana = alguien(0xA0);
    firmas(yo);
    mensajes(yo, ana);
    contacto(yo, ana);
    sesion();
    printf("No cabe: %d\n", atoi(((Array *)((Dada)de("borrados"))(e, clase))->datos));
    puts("FIN");
    return NULL;
}

int main(int argc, char **argv) {
    static struct JNINativeInterface t;
    static struct JNIInvokeInterface v;
    if (argc != 2) MAL("uso: pila-puente <libclavero_nucleo.so>\n");
    void **sitios = (void **)&t;
#define PON(n) sitios[n] = (void *)falta##n;
    TODAS(PON)
    t.GetVersion = get_version;
    t.FindClass = find_class;
    t.NewGlobalRef = t.NewLocalRef = nueva_ref;
    t.DeleteGlobalRef = t.DeleteLocalRef = suelta_ref;
    t.PushLocalFrame = t.EnsureLocalCapacity = marco;
    t.PopLocalFrame = fin_de_marco;
    t.ExceptionCheck = hay_excepcion;
    t.ExceptionOccurred = excepcion;
    t.ExceptionClear = sin_excepcion;
    t.GetMethodID = t.GetStaticMethodID = metodo;
    t.IsSameObject = la_misma;
    t.IsInstanceOf = es_de;
    t.IsAssignableFrom = es_clase;
    t.NewObjectA = objeto;
    t.CallObjectMethodA = t.CallStaticObjectMethodA = llama;
    t.NewStringUTF = cadena;
    t.GetArrayLength = largo;
    t.NewByteArray = nuevo_array;
    t.NewCharArray = nuevo_array_c;
    t.NewLongArray = nuevo_array_j;
    t.GetByteArrayRegion = lee_b;
    t.GetCharArrayRegion = lee_c;
    t.GetIntArrayRegion = lee_i;
    t.GetLongArrayRegion = lee_j;
    t.SetByteArrayRegion = escribe_b;
    t.SetCharArrayRegion = escribe_c;
    t.SetIntArrayRegion = escribe_i;
    t.SetLongArrayRegion = escribe_j;
    t.RegisterNatives = registra;
    t.GetJavaVM = da_vm;
    t.GetObjectRefType = tipo_de_ref;
    env_ = &t;
    v.GetEnv = da_env;
    vm_ = &v;
    void *so = dlopen(argv[1], RTLD_NOW);
    if (!so) MAL("%s\n", dlerror());
    jint (*carga)(JavaVM *, void *) = (jint(*)(JavaVM *, void *))dlsym(so, "JNI_OnLoad");
    if (!carga || carga(&vm_, NULL) != JNI_VERSION_1_6) MAL("el núcleo no carga\n");
    clase = (jclass)array(0, 1);
    pthread_attr_t a;
    pthread_t h;
    pthread_attr_init(&a);
    pthread_attr_setstacksize(&a, 4u << 20);
    if (pthread_create(&h, &a, medir, NULL)) MAL("sin hilo\n");
    pthread_join(h, NULL);
    return 0;
}
