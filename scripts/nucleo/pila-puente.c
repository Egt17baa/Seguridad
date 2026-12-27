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
static void lee_j(JNIEnv *e, jlongArray a, jsize en, jsize n, jlong *d) { (void)e; lee(a, en, n, d); }
static void escribe_b(JNIEnv *e, jbyteArray a, jsize en, jsize n, const jbyte *d) { (void)e; escribe(a, en, n, d); }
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
// Las tres llamadas, seguidas y desde la misma función, como en PilaDelPuente.kt.
#define MIDE(nombre, llama, despues) do { \
        int menos = 1 << 30, mas = 0; \
        for (int vez = 0; vez < ANTES + VECES; vez++) { \
            pintar(&env_, clase); \
            llama; \
            int baja = leer(&env_, clase); \
            despues; \
            if (vez >= ANTES) { if (baja < menos) menos = baja; if (baja > mas) mas = baja; } \
        } \
        printf("%s: %d a %d\n", nombre, menos, mas); \
    } while (0)

typedef void (*Nada)(JNIEnv *, jclass);
typedef jint (*Entero)(JNIEnv *, jclass);
typedef jlong (*Identidad)(JNIEnv *, jclass, jbyteArray, jbyteArray, jbyteArray);
typedef void (*Soltar)(JNIEnv *, jclass, jlong);
typedef jbyteArray (*Cifrar)(JNIEnv *, jclass, jboolean, jlong, jcharArray, jbyteArray, jbyteArray, jbyteArray);
typedef jbyteArray (*Abrir)(JNIEnv *, jclass, jlong, jbyteArray, jbyteArray);
typedef jlong (*NuevoCifrar)(JNIEnv *, jclass, jbyteArray, jbyteArray, jbyteArray, jbyteArray, jbyteArray, jbyteArray);
typedef jlong (*NuevoAbrir)(JNIEnv *, jclass, jlong, jbyteArray);
typedef jbyteArray (*Nombre)(JNIEnv *, jclass, jlong, jbyteArray);
typedef jint (*Lote)(JNIEnv *, jclass, jlong, jbyteArray, jint, jboolean, jbyteArray);
typedef jbyteArray (*Aead)(JNIEnv *, jclass, jint, jboolean, jbyteArray, jbyteArray, jbyteArray, jbyteArray);
typedef jbyteArray (*Envolver)(JNIEnv *, jclass, jcharArray, jint, jbyteArray, jlong, jlongArray, jbyteArray, jbyteArray, jbyteArray, jbyteArray);
typedef jbyteArray (*AbrirClave)(JNIEnv *, jclass, jcharArray, jbyteArray, jlong, jlongArray, jbyteArray, jbyteArray, jbyteArray);

static jbyteArray de_base64url(jbyteArray token, int salta) {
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
    return (jbyteArray)a;
}

static void *medir(void *nada) {
    (void)nada;
    JNIEnv *e = &env_;
    Nada pintar = (Nada)de("pintar");
    Entero leer = (Entero)de("leer");
    MIDE("Control de 64 KiB", ((Nada)de("fondo"))(e, clase), );
    MIDE("Entrada vacía", ((Nada)de("vacia"))(e, clase), );
    // R74: no cuenta para la `ZONA` de `borrar_pila`. Solo usa vectores públicos y no borra.
    MIDE("Autoprueba, que no borra", ((Nada)de("autoprueba"))(e, clase), );

    jbyteArray clave = bytes(0x80, 32), nonce = bytes(0x40, 12), vacio = bytes(0, 0), poco = bytes(0, 16);
    Aead aead = (Aead)de("aead");
    for (int alg = 1; alg <= 6; alg++) {
        char que[32];
        snprintf(que, sizeof que, "Cifrado %d", alg);
        MIDE(que, aead(e, clase, alg, JNI_TRUE, clave, nonce, vacio, poco), );
    }

    jcharArray maestra = letras("maestra inventada");
    jbyteArray formato = texto("seguridad-vault"), sal_texto = texto("c2FsIGludmVudGFkYS4uLg=="), sal = bytes(0x10, 16), dek = bytes(0x60, 32);
    Array *campos = array(6, 8);
    memcpy(campos->datos, (jlong[]){4, 1024, 1, 1, 3, 1790000000000}, 48);
    Envolver envolver = (Envolver)de("bovedaEnvolverClave");
    AbrirClave abrir_clave = (AbrirClave)de("bovedaAbrirClave");
    jbyteArray envuelta = NULL;
    MIDE("Bóveda, envolver su clave", envuelta = envolver(e, clase, maestra, 1, sal, 262144, (jlongArray)campos, formato, sal_texto, dek, nonce), );
    MIDE("Bóveda, abrir su clave", abrir_clave(e, clase, maestra, sal, 262144, (jlongArray)campos, formato, sal_texto, envuelta), );

    Identidad identidad = (Identidad)de("identidadNueva");
    Soltar soltar_identidad = (Soltar)de("identidadSoltar"), soltar_archivo = (Soltar)de("contactoSoltar");
    jbyteArray ed = bytes(0, 32), kem = bytes(0, 1216), ed_ana = bytes(0, 32), kem_ana = bytes(0, 1216), ikm = bytes(0x40, 64);
    jlong yo = identidad(e, clase, bytes(0, 32), ed, kem), ana = identidad(e, clase, bytes(0xA0, 32), ed_ana, kem_ana), id = 0;
    jbyteArray semilla = bytes(0, 32), otra_ed = bytes(0, 32), otra_kem = bytes(0, 1216);
    MIDE("Identidad nueva", id = identidad(e, clase, semilla, otra_ed, otra_kem), soltar_identidad(e, clase, id));

    Cifrar cifrar = (Cifrar)de("mensajeCifrar");
    Abrir abrir = (Abrir)de("mensajeAbrir");
    jcharArray claro = letras("Un texto inventado");
    jbyteArray token = NULL, firmante = bytes(0, 33);
    MIDE("Mensaje, cifrar", token = cifrar(e, clase, JNI_TRUE, yo, claro, ed_ana, kem_ana, ikm), );
    jbyteArray mensaje = de_base64url(token, 5), sale = NULL;
    MIDE("Mensaje, abrir", sale = abrir(e, clase, ana, mensaje, firmante), );
    if (((Array *)sale)->n != 18 || memcmp(((Array *)sale)->datos, "Un texto inventado", 18)) MAL("el mensaje no es el mismo\n");

    NuevoCifrar nuevo_cifrar = (NuevoCifrar)de("contactoNuevoCifrar");
    NuevoAbrir nuevo_abrir = (NuevoAbrir)de("contactoNuevoAbrir");
    Nombre nombre = (Nombre)de("contactoNombre");
    Lote lote = (Lote)de("flujoLote");
    jbyteArray cabeza = bytes(0, 1132), prefijo = bytes(0x20, 7);
    MIDE("Archivo para un contacto, nuevo", id = nuevo_cifrar(e, clase, ed_ana, kem_ana, ed, ikm, prefijo, cabeza), soltar_archivo(e, clase, id));
    MIDE("Archivo para un contacto, empezar a abrir", id = nuevo_abrir(e, clase, ana, cabeza), soltar_archivo(e, clase, id));
    jlong cifra = nuevo_cifrar(e, clase, ed_ana, kem_ana, ed, ikm, prefijo, cabeza), abre = nuevo_abrir(e, clase, ana, cabeza);
    nombre(e, clase, abre, nombre(e, clase, cifra, texto("doc.pdf")));
    jbyteArray registro = bytes(7, 65536), vuelta = bytes(0, 65536), sellados[ANTES + VECES];
    for (int i = 0; i < ANTES + VECES; i++) sellados[i] = bytes(0, 65552);
    MIDE("Archivo para un contacto, cifrar un lote", lote(e, clase, cifra, registro, 65536, JNI_FALSE, sellados[vez]), );
    MIDE("Archivo para un contacto, abrir un lote", lote(e, clase, abre, sellados[vez], 65552, JNI_FALSE, vuelta), );
    if (memcmp(((Array *)registro)->datos, ((Array *)vuelta)->datos, 65536)) MAL("el archivo no es el mismo\n");
    puts("FIN");
    return NULL;
}

int main(int argc, char **argv) {
    static struct JNINativeInterface_ t;
    static struct JNIInvokeInterface_ v;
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
    t.GetByteArrayRegion = lee_b;
    t.GetCharArrayRegion = lee_c;
    t.GetLongArrayRegion = lee_j;
    t.SetByteArrayRegion = escribe_b;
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
