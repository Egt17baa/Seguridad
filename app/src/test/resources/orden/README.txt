El orden de los títulos y el host de la búsqueda, como los da Android (3.0, parte 3, tarea 3.6, paso 1).

Los escribe app/src/canario/java/app/seguridad/canario/ListasDeOrden.kt en un emulador, con el Collator, el IDN y las tablas de
Unicode de esa versión de Android, y los recoge scripts/emulador/listas.sh. Son títulos y enlaces inventados: no se cambian a mano.
Si cambian los títulos o los hosts del generador, se vuelven a sacar los cuatro, y ListasDeOrdenTest lo exige.

  api33.txt, hosts-api33.txt   Android 13, imagen aosp_atd x86_64, ICU 70.1, Unicode 14
  api36.txt, hosts-api36.txt   Android 16, imagen aosp_atd x86_64, ICU 76.1, Unicode 16. Si difieren, mandan estos (D3-7).

api*.txt: dos partes, cada una con su cabecera. «# plainTitle» es el orden de la lista y de Favoritos, que comparan
plainTitle(title); «# titulo», el de los contactos, que comparan el título tal cual. Las líneas van en orden, y cada una es un grupo
de títulos empatados: en hexadecimal de UTF-16BE, separados por un espacio y ordenados por ese valor. Lo que se escribe en las dos
partes es el título, no lo que da plainTitle. El título vacío no está: no se podría escribir.

hosts-*.txt: una línea por enlace, con el enlace, un tabulador y lo que da searchHost, los dos en hexadecimal; «-» es nulo.

En qué difieren las dos API: en «ᶉ», las comillas tipográficas, seis números romanos, «₧» y «₨». Sin ellos, el orden es idéntico,
en los títulos y en los contactos. Los dos archivos de hosts son iguales.
