# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# kotlinx.serialization: keep generated serializers of the app's @Serializable DTOs.
-keepattributes *Annotation*, InnerClasses, Signature, Exceptions, RuntimeVisibleAnnotations, AnnotationDefault
-dontnote kotlinx.serialization.**
-keepclassmembers @kotlinx.serialization.Serializable class app.seguridad.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class app.seguridad.**$$serializer { *; }
-keepclasseswithmembers class app.seguridad.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# 3.0, part 0: the Rust core finds these classes by name (RegisterNatives in JNI_OnLoad, and the exception it throws
# with its (int) constructor). Renaming or removing them would make the .so fail to load or to throw.
-keep class app.seguridad.nucleo.NucleoNativo { native <methods>; }
-keep class app.seguridad.nucleo.NucleoFormatos { native <methods>; }
-keep class app.seguridad.nucleo.NucleoBoveda { native <methods>; }
-keep class app.seguridad.nucleo.NucleoPk { native <methods>; }
-keep class app.seguridad.nucleo.NucleoSesion { native <methods>; }
-keep class app.seguridad.nucleo.NucleoException { <init>(int); }
