PROYECTO WEBPAY PLUS + MYSQL

REQUISITOS
1. JDK 21 (java y javac deben mostrar version 21).
2. MySQL Server iniciado en localhost:3306.
3. Usuario MySQL root. Por defecto, contraseña vacía.

SI ROOT TIENE CONTRASEÑA
En CMD, antes de ejecutar:
  set DB_PASSWORD=TU_CLAVE
  EJECUTAR_DEMO.bat

EJECUCIÓN
1. Doble clic en EJECUTAR_DEMO.bat.
2. Esperar "Started EcommerceApplication".
3. Abrir http://localhost:8081

La base ecommerce se crea si no existe. Hibernate crea o actualiza la tabla transacciones.
