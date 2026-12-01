---
name: design-decisions
description: Format and discipline for recording technical decisions in this challenge - every decision states the chosen option, two or three evaluated alternatives, the accepted cost, and when it would be revisited. Use when making or documenting any architectural, data modeling, library, or trade-off decision, or when preparing answers for the interview defense.
---

# Cómo registramos una decisión

Este challenge se evalúa por la capacidad de justificar decisiones. Una decisión sin
alternativas evaluadas y sin costo asumido está incompleta.

## Formato

Cada decisión se agrega a la tabla de `docs/SPEC.md` y, si es relevante para la
presentación, se desarrolla en `docs/solucion.md` con esta estructura:

```markdown
### D-07 Cupo diario con contador atómico

**Contexto.** Hay que limitar cuántas notificaciones recibe una persona por día, con
hasta 139 envíos por segundo y varias instancias de la app.

**Elegimos.** Tabla contador con `INSERT ... ON CONFLICT DO UPDATE ... RETURNING`.

**Alternativas.**
- `COUNT(*)` sobre la bitácora: una consulta menos y cero tablas nuevas, pero dos
  requests concurrentes pueden pasar el cupo a la vez.
- Contador en Redis: O(1) y descarga la base, pero suma una pieza de infraestructura
  que el enunciado no tiene y abre la pregunta de qué pasa si Redis y Postgres
  se desincronizan.

**Costo que aceptamos.** Una tabla y una escritura más por envío, y contención por
fila cuando la misma persona recibe muchas notificaciones a la vez.

**Lo revisaríamos si.** El cupo pasa a depender de ventanas móviles o de reglas por
categoría con varios límites simultáneos.
```

## Reglas

- Entre dos y tres alternativas reales. Una alternativa de relleno se nota.
- El costo tiene que ser concreto ("una escritura más por envío"), no genérico
  ("algo más de complejidad").
- Si la opción elegida es la más simple, decí explícitamente qué problema **no**
  resuelve. Eso es lo que distingue simplicidad de ingenuidad.
- Preferí descartar por *contexto* ("el enunciado da un monolito con Postgres y
  139 req/s") antes que por gusto ("Kafka es complejo").

## Trampa a evitar

No justifiques con experiencia previa de otro contexto. Haber usado Kafka para
pagos no justifica Kafka acá: lo que justifica es el volumen, el acoplamiento y la
infraestructura disponible en *este* enunciado. Si una herramienta conocida no entra,
decilo como decisión consciente y explicá cuándo sí entraría.
