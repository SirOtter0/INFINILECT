# Protección recomendada para main

Guía para el propietario. La configuración de GitHub queda pendiente.
GitHub Free incluye [protección de ramas](https://docs.github.com/en/repositories/configuring-branches-and-merges-in-your-repository/managing-protected-branches/about-protected-branches)
en repositorios públicos. Si el plan o la visibilidad cambian, comprobar la
disponibilidad sin contratar servicios. Una convención manual ofrece menos
garantías que una regla aplicada por GitHub.

1. Esperar una ejecución correcta de **Verification** en los dos sistemas.
   Abrir *Settings → General → Pull Requests*. Permitir *Allow merge commits*.
   Para conservar la ascendencia, desmarcar *Allow squash merging* y *Allow
   rebase merging* si se quiere imponer el mismo método a todas las ramas.
2. En *Settings → Branches → Add classic branch protection rule*, usar el
   patrón exacto `main`. Revisar si ya hay otra regla que coincida. Marcar
   *Require a pull request before merging*. Dejar desmarcadas *Require
   approvals*, revisión de propietarios de código y aprobación del último
   envío. Un autor único no puede aprobar su propia PR. Es razonable exigir
   la resolución de conversaciones.
3. Activar *Require status checks to pass before merging* y *Require
   branches to be up to date before merging*. Seleccionar los dos contextos
   reales de GitHub Actions, `verify (ubuntu-24.04)` y `verify (windows-2022)`.
   Comprobar la aplicación de origen. Si faltan en la lista, ejecutar la CI
   y volver a abrir la regla. No sustituirlos por el nombre del workflow.
4. Activar *Do not allow bypassing the above settings* para incluir al
   administrador. Dejar desmarcadas *Allow force pushes*, *Allow deletions*,
   *Require linear history* y *Lock branch*. Evitar excepciones de actores.
   Guardar y comprobar en la PR que GitHub exige ambos trabajos, permite al
   propietario fusionar tras su éxito y no exige autoaprobación.
5. En *Settings → Actions → General → Workflow permissions* usar permisos
   de lectura y desactivar la creación y aprobación de PR por Actions. El
   workflow solicita únicamente `contents: read`, sin credenciales persistidas.
   Reservar administración al propietario y conceder a colaboradores solo los
   permisos imprescindibles. Revisar personalmente .github, gradle, scripts
   de construcción, tools y packaging. Un CODEOWNERS opcional puede orientar
   las revisiones, sin imponer la aprobación del propio autor.

## Aceptación y trazabilidad

Conservar la revisión externa y las huellas fuera de GitHub. Ante cualquier
cambio de base, actualizar mediante merge, repetir la validación y congelar
otra vez. Elegir **Create a merge commit** tras la aprobación. Confirmar con
`git merge-base --is-ancestor SHA_APROBADO origin/main` que el commit sigue
accesible y comparar los árboles Git. Una futura etiqueta debe contener esa
revisión. Cualquier reconstrucción que incruste otro SHA requiere sus propias
sumas, fuentes, CI y aceptación. Revisar periódicamente las reglas y los
permisos. Quien administra el repositorio puede cambiar la propia protección.

[Procedimiento oficial](https://docs.github.com/en/repositories/configuring-branches-and-merges-in-your-repository/managing-protected-branches/managing-a-branch-protection-rule)
