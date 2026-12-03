# Central de Notificaciones

## 1. Requisitos de la solución

Más de 25 equipos avisan por su cuenta. El problema es que el mismo aviso sale dos
veces, que una persona recibe demasiados el mismo día, que el canal lo elige quien
llama, que a veces avisa la web y no la API, y que nadie puede decir a quién se le
avisó. Estos resultados tienen que poder verificarse.

| # | Requisito |
|---|---|
| 1 | Una notificación se describe en un solo lugar: qué pasó, de qué tipo es, qué tan urgente es y con qué datos. Cumplido cuando un dato de otro tipo se rechaza y el correo no vuelve a declarar esa descripción. |
| 2 | Quien dispara el aviso no elige el canal. Cumplido cuando el mismo llamado manda el correo si el email está habilitado para esa categoría, y no registra nada si se apaga, sin tocar la definición. |
| 3 | El mismo hecho no genera dos correos. Cumplido cuando dos llamados para la misma persona y el mismo día dejan una sola fila y un solo envío, también si el segundo llega después de archivar el primero. |
| 4 | Una persona recibe como máximo N avisos normales por día de su empresa. Cumplido cuando el siguiente queda registrado como no enviado, ese descarte no consume cupo, una crítica sale igual, y el día cambia a la medianoche local. |
| 5 | Quien no tiene email no genera un intento al proveedor. Cumplido cuando el caso queda en el historial con el motivo y el contador del día no se mueve. |
| 6 | Registrar el aviso no depende de que el proveedor esté en línea. Cumplido cuando el llamado retorna al guardar la intención; un fallo transitorio se reintenta, uno permanente se descarta, y una racha de fallos pausa la salida sin gastar los intentos de lo que sigue en cola. |
| 7 | Se puede responder a quién se avisó, cuándo, por qué canal y por qué no. Cumplido cuando el historial filtra por empresa, persona, código, canal, estado y fechas, incluye lo archivado y no muestra filas de otra empresa. |
| 8 | Un canal nuevo no reescribe las definiciones existentes. Cumplido cuando se agrega el medio, su contenido y una línea de ruteo, y la aplicación no arranca si esa ruta no tiene contenido. |

**Pregunta para el revisor.** ¿Solucionando estos requisitos resolvemos el problema
inicial? ¿Son lo bastante específicos para que un ingeniero sepa cuándo la misión
está cumplida?

## 2. Solución propuesta

### Descripción

El equipo no arma el correo. Dice qué pasó y para quién: por ejemplo, que Camila
cumple años el 2 de diciembre. La central valida que esos datos sean los de un
cumpleaños, busca a la persona dentro de su empresa y elige el canal con una
política de categoría, urgencia y canales prendidos. Hoy esa celebración sale por
email.

Antes de encolar aplica el cupo. El día es el de la zona de la empresa: en Chile un
corte a medianoche UTC cae a las 21:00, y la persona podría recibir dos cupos en la
misma jornada. Si el cupo está lleno, o si no hay email, no llamo al proveedor y
dejo una fila con el motivo. Si el aviso es crítico, el cupo no aplica y tampoco se
consume.

Lo que se guarda ahí es la intención, en la misma transacción de quien llamó. Si no
puedo registrarla, falla la operación de negocio: prefiero eso a perder el aviso en
silencio. El llamado retorna en ese punto. El proveedor no participa.

Cada instancia, unos segundos después, toma un lote de filas vencidas con un bloqueo
que saltea las que ya tiene otra. Arma el correo y lo manda. Si el proveedor acepta,
la fila queda enviada. Si el error es transitorio o un límite de tasa, queda para
reintentar con una espera que crece y un poco de azar, para que las instancias no
peguen todas juntas. Si el error es permanente, se descarta. Si el proveedor falla
varias veces seguidas, dejo de drenar un rato: si no, una caída de minutos quema los
reintentos de toda la cola.

Un job mueve a un archivo las filas terminadas y viejas, para que la cola no
arrastre el histórico. El historial lee las dos tablas, y la clave viaja con el
archivo: si no, un reintento posterior al corte volvería a salir.

### Diagrama de arquitectura

Qué mirar: el llamado nunca toca al proveedor. Entre la transacción de negocio y
SendGrid solo hay una fila en Postgres. La web y el módulo del equipo entran por el
mismo punto.

```mermaid
flowchart TB
    Equipo["Módulo del equipo"]
    Web["Web y API de auditoría"]
    Central["Central: validar, rutear, cupo, encolar"]
    Worker["Worker de cada instancia"]
    DB[("PostgreSQL")]
    Proveedor["SendGrid o el proveedor falso"]

    Equipo --> Central
    Web --> Central
    Central -->|"intención, en la transacción de quien llamó"| DB
    Worker -->|"toma filas libres"| DB
    Worker --> Proveedor
    Web -->|"historial sobre cola y archivo"| DB
```

### Diagrama de infraestructura

Qué mirar: no hay un proceso worker aparte ni un broker. Cada instancia hace de web
y de worker. Lo único compartido es Postgres. El techo de salida es la cantidad de
instancias por el tamaño del lote, dividido el intervalo de sondeo.

```mermaid
flowchart LR
    Cliente["Navegador y módulos del monolito"]
    subgraph Cluster["Instancias EC2"]
        A["Instancia 1"]
        B["Instancia 2"]
    end
    DB[("PostgreSQL")]
    SG["SendGrid"]

    Cliente --> Cluster
    A --> DB
    B --> DB
    A --> SG
    B --> SG
```

### Limitaciones

Dejé afuera el resumen diario, las bajas voluntarias y las plantillas editables. El
cupo ya responde el spam del enunciado; agrupar lo que sobra es otro mecanismo. El
opt-out es una decisión legal y por país, y si la persona eligiera el canal
volveríamos a perder lo crítico al apagar un medio. Editar el texto en la base evita
un deploy, y pasa los errores de variables de la compilación al runtime.

**La cola vive en Postgres y cada instancia la sondea.** Lo comparé con mandar el
correo dentro del request, que acopla el alta al proveedor, y con una tarea en
memoria, que se pierde si cae la instancia. Un broker sería lo natural con otro
volumen: acá hay un monolito, Postgres y unos 139 envíos por segundo de promedio. El
costo es una demora del orden del intervalo de sondeo, y que la base es también la
cola.

**Un solo alta lo garantiza un índice único.** La clave la define cada
notificación: el cumpleaños es una vez por persona y por día. Descarté deduplicar en
memoria, porque no cubre dos instancias, y reservar la clave en Redis antes de
insertar: si la transacción revierte, queda marcado como enviado algo que nunca
salió. El costo es que cada definición tiene que decir qué hace único al hecho. Dos
instancias no se llevan la misma fila, porque el envío ocurre con ella bloqueada.

**El cupo es un contador por empresa, persona y día local.** Contar filas del
historial no agrega una tabla, y dos envíos a la vez pueden pasarse del límite.
Redis descargaría la base, y el incremento quedaría fuera de la transacción. El
costo es una escritura más por envío y contención cuando la misma persona recibe
muchos avisos juntos. El número es uno para toda la plataforma.

**El canal sale de la configuración, y si falta el contenido la aplicación no
arranca.** Si lo eligiera quien llama, o si cada definición listara sus canales,
agregar Slack obligaría a tocarlas todas. El costo es que un contenido faltante tira
abajo el deploy, y que el ruteo por categoría puede quedar grueso para un caso muy
particular.

La interfaz es de servidor y austera. Por defecto no sale un correo real: hay un
proveedor falso para la demo y SendGrid detrás de una configuración. El filtro de
fechas de la pantalla corta el día en UTC; el cupo sí usa la zona de la empresa.
Quien consulte la API puede pasar el rango en instantes exactos.

### Especificaciones técnicas

| Requisito | Cómo se satisface |
|---|---|
| 1 | Una definición por notificación, con datos tipados. El correo es una plantilla aparte, registrada por código. |
| 2 | La política mira categoría, urgencia y canales prendidos. Apagar el email es cambiar configuración. |
| 3 | Índice único sobre la clave. Un reintento reconoce la fila existente, también si ya se archivó. |
| 4 | Contador atómico con el día en la zona de la empresa. El descarte queda registrado y devuelve el lugar. Lo crítico no pasa por el contador. |
| 5 | Sin email la fila queda suprimida con motivo, sin llamada al proveedor y sin tocar el cupo. |
| 6 | El llamado inserta y retorna. El worker reintenta lo transitorio, descarta lo permanente y pausa la salida si el proveedor falla seguido. |
| 7 | Historial por empresa, con filtros, leyendo la cola y el archivo. Sin empresa elegida no lista nada. |
| 8 | Definición, contenido del canal y ruteo están separados. Al arrancar se rechaza una ruta sin contenido. |

**Pregunta para el revisor.** ¿El diseño explica cómo se abordan los requisitos?
¿Queda claro qué se implementó y cómo se satisface cada uno?

## 3. Riesgos

**El worker entrega al menos una vez.** Dos instancias no toman la misma fila: el
envío corre con el bloqueo puesto. La clave única evita un segundo alta del mismo
hecho. Si el proceso muere después de que el proveedor aceptó y antes de confirmar
la transacción, la fila sigue pendiente y puede salir de nuevo. En producción
sumaría una métrica de duplicados. Lo asumo porque ese hueco es estrecho y un broker
no lo cierra: si yo mando dos veces, SendGrid manda dos veces.

**Una caída del proveedor puede quemar los reintentos.** Sin una pausa, unos minutos
caído alcanzan para agotar los intentos de toda la cola y descartar avisos que sí
había que mandar. El circuito frena el drenado y los errores permanentes no se
reintentan. El costo es un corte simple, sin métricas ni prueba en semiabierto: en
producción lo pasaría a una librería con alertas. A este volumen el único grifo es
el worker; no puse un limitador de tasa aparte. Lo revisaría si el proveedor nos
corta por debajo del techo de sondeo.

**La tabla operativa crece con el volumen.** Medio millón de altas por hora deja de
ser una cola. El worker consulta un índice solo de lo pendiente, y un job mueve lo
terminado a un archivo. El costo es otro job y un historial que lee dos tablas.
Particionar por mes queda para cuando la retención real lo pida. En esa bitácora hay
datos personales: guardo el email usado y un payload chico, y toda lectura exige la
empresa. Cifrar, enmascarar y poner plazo de retención es trabajo de producción, no
de esta prueba.

**Un equipo puede marcar todo como crítico y saltear el cupo.** La urgencia la
declara la definición, no quien llama en el momento, y eso pasa por revisión de
código. El costo es de gobierno: sin un dueño de la política, el anti-spam se vacía
en unos meses. Además el cupo descarta lo que se pasa, en vez de agruparlo. El
motivo queda auditado; el resumen diario es el paso siguiente si se prefiere no
perder esos avisos.

**Pregunta para el revisor.** ¿Están los riesgos principales, con impacto y
viabilidad evaluados?
