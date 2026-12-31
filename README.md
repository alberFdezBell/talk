# Talk

Aplicación Android minimalista de transcripción de voz a texto **100% offline** en tiempo real usando [TinyASR](https://github.com/dkaraush/tinyasr) (`en-es-it-pt`).

## Flujo de uso

- **Cuadro de texto**: editable en cualquier momento; al tocarlo mientras escucha, pausa la transcripción automáticamente.
- **Eliminar**: botón superior con diálogo de confirmación antes de borrar el texto.
- **Copiar**: copia todo el texto al portapapeles.
- **Micrófono**: inicia o pausa la escucha en tiempo real; al reanudar, añade el nuevo texto a continuación (con espacio automático si hace falta).
- **Idioma**: selector rápido `ES` / `EN` en la cabecera (modelo offline incluido en la APK).

## Releases

Cada push a `main` compila la librería nativa de TinyASR, firma la APK y publica una Release en GitHub con el archivo `.apk` listo para instalar.
