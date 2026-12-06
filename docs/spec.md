# Спецификация системы — Задание 3-1-2: взаимодействующие процессы

**Дисциплина:** Модели объектов и процессов информационных систем (ЛЭТИ)
**Базовая работа:** 3-1-1, **Вариант 1** — «Включение нового комплектующего в справочник» (сохраняется полностью).
**Новый демонстрационный пример:** раздел 3 `task_3-1-2.md` — «Подготовка заказа на поставку»: процессы **заказа** (`order`) и **проверки заказчика** (`company`), связанные направленными связями и событиями.
**Стек:** Java 25, Maven, Jackson YAML/JSON, JUnit 6. Сторонние логгеры, СУБД, брокеры и таймеры не используются.
**Статус документа:** исходное задание для этапов `developer` и `tester-qa`; основа раздела «Устройство системы» отчёта.

Документ описывает **приращение** к системе 3-1-1: те части, которые не упомянуты явно, продолжают работать по прежним правилам (§8). В `src/main/java` и `config/*.yaml` по-прежнему **нет ни одного** идентификатора класса, состояния, действия, роли, связи, события или предиката конкретного варианта — всё приходит из YAML.

---

## 1. Задание и объём расширения

### 1.1. Что сохраняется из 3-1-1

| Механизм 3-1-1 | Состояние в 3-1-2 |
|---|---|
| Классы, параметры, `min`/`max`/`default`, наследование `parent` | Без изменений |
| Готовые объекты, значения которых загружаются в память | Без изменений, добавлено поле `links` |
| Шаблон процесса, привязанный к **точному** классу; не более одного шаблона на класс | Без изменений, шаблонов теперь несколько (по одному на класс) |
| Роли пользователей, `create_roles`, `State.roles` | Без изменений |
| ДНФ-условия: `Or`/`And`/`Not`/`Always`, `not <id>` | Без изменений, добавлен новый вид предиката |
| Предикаты параметра и класса, семантика `null` и `default` | Без изменений |
| Команды `start` / `action`, порядок диагностики, «отказ не меняет состояние» | Без изменений, добавлены шаги `emit` и доставки событий |
| Журнал JSONL, одна запись на команду, поля `command`, `user`, `object`, `state_before`, `state_after`, `result`, `reason` | Без изменений, добавлен признак вида записи и сквозные идентификаторы; появились записи событий |
| Демонстрационный сценарий — данные (`config/demo.yaml`), а не код | Без изменений, сценарий дополнен блоком взаимодействия |

### 1.2. Что добавляется

| № | Требование `task_3-1-2.md` | Механизм |
|---|---|---|
| 1 | Направленные именованные связи объектов (§2 «Связи объектов») | `Obj.links : Map<String, List<String>>`, поле `links` в `objects.yaml` |
| 2 | «Последнее успешное действие пользователя» как принятое решение (§2 «Условия по связанным процессам») | `ProcessInstance.lastActionId`, обновляется **только** успешным пользовательским `action` |
| 3 | Условия по состоянию и последнему действию связанного процесса, `=`/`!=`, агрегаторы `all`/`any`, пустые связи, незапущенные процессы, `null`, `not`, ДНФ | `LinkedProcessPredicate` + Strategy `Aggregate` (`AllAggregate`, `AnyAggregate`) |
| 4 | Исходящие события `emit` и событийные переходы `on_event` + `source` с FIFO-очередью в памяти | `EmitSpec`, `EventMessage`, `EventTransition`, очередь в `ProcessEngine` |
| 5 | Раздельное журналирование команд и каждой попытки обработки события с привязкой к породившей команде/событию | `AuditEntry` (sealed) → `CommandEntry` / `EventEntry`, поля `command_id`, `event_id`, `caused_by_event` |

**Обязательны оба механизма взаимодействия:** согласование через условие (п. 3) **и** передача события (п. 4). В демонстрации показаны оба.

### 1.3. Ключевые архитектурные инварианты

1. **Модель отделена от механизма.** `StateMachine` (шаблон) и `Obj` (данные) неизменяемы после загрузки; изменяемое состояние — только `ProcessInstance` (`stateId`, `lastActionId`) и очередь сообщений в `ProcessEngine`.
2. **Единственная мутация командой.** Состояние меняется только после того, как найден **ровно один** подходящий переход. Шаги `emit` проверяются **до** мутации; доставка событий выполняется **после** неё и никогда её не откатывает.
3. **События создаёт только сервис.** Внешний ввод принимает только `start` и `action`; событие не может быть подано пользователем.
4. **Порядок доставки — FIFO.** Все сообщения, порождённые командой, обрабатываются последовательно до возврата управления из `ProcessService.send`, до следующей пользовательской команды. Новые сообщения добавляются в **конец** очереди.
5. **Журнал — единственный источник истории.** Одна запись на команду и одна запись на каждую попытку доставки (успех, отказ, ошибка). Восстановление состояния из журнала не выполняется.

---

## 2. Предметная модель

### 2.1. Классы объектов

Классы варианта 1 (`item`, `component`) сохранены без изменений. Добавлены два класса нового примера:

```mermaid
classDiagram
    direction BT
    class Item["Изделие (item)"] {
        designation : string
        mass : decimal, min 0.001, max 1000, default 1.0
    }
    class Component["Комплектующее изделие (component)"] {
        mass : decimal, min 0.001, max 250, default 0.5 (переопределён)
        is_produced : string, default "no"
        suppliers_count : integer, min 0, max 20, default 0
        supplier_approved : string, default "no"
        tech_process_approved : string, default "no"
    }
    class Order["Заказ на поставку (order)"] {
        designation : string
        amount : integer, min 1, max 100000, default 1
    }
    class Company["Заказчик (company)"] {
        name : string
        region : string, default "RU-SP"
    }
    Component --|> Item : parent
```

| Класс | Параметр | Тип | `min` | `max` | `default` | Назначение |
|---|---|---|---|---|---|---|
| `order` | `designation` | `string` | — | — | нет | обозначение заказа |
| `order` | `amount` | `integer` | **1** | **100000** | **1** | сумма заказа; проверяется `in_range` |
| `company` | `name` | `string` | — | — | нет | наименование заказчика; проверяется `filled` |
| `company` | `region` | `string` | — | — | `"RU-SP"` | значение по умолчанию (не участвует в условиях) |

Новые классы **не** используют наследование: механизм наследования уже показан парой `item` → `component` и в 3-1-2 не дублируется. Шаблоны процессов к классам `order` и `company` привязаны точно, как и раньше.

### 2.2. Направленные именованные связи

**Связь** — запись у объекта: «имя связи → список идентификаторов связанных объектов». Хранится **отдельно** от значений параметров (`values`), параметрами классов не объявляется.

```mermaid
flowchart LR
    subgraph O["Класс order (заказы)"]
        o1["order-1"]
        o2["order-2"]
        o3["order-3"]
        om["order-multi"]
        oq["order-quick"]
        oh["order-heavy"]
        oo["order-orphan"]
    end
    subgraph C["Класс company (заказчики)"]
        c1["company-1"]
        c2["company-2"]
        c3["company-3"]
        c4["company-4"]
        c5["company-5"]
        c9["company-9"]
    end
    o1 -- "customer" --> c1
    c1 -- "orders" --> o1
    o2 -- "customer" --> c2
    c2 -- "orders" --> o2
    o3 -- "customer" --> c3
    c3 -- "orders" --> o3
    oo -- "customer" --> c9
    c9 -- "orders" --> oo
    om -- "customer" --> c1
    om -- "customer" --> c2
    oq -- "customer" --> c4
    oq -- "customer" --> c5
    c4 -- "orders" --> oq
    c5 -- "orders" --> oq
    oh -- "customer" --> c1
```

Правила:

1. Связь **направленная**: запись `order-1.customer = [company-1]` **не создаёт** `company-1.orders`. Обратная связь задаётся явно и независимо.
2. Связи, объявленные в одну сторону, могут быть **несимметричными по составу**: `order-multi.customer = [company-1, company-2]`, но `company-1.orders = [order-1]`. Событие от `company-1` уйдёт только в `order-1`. Это допустимо и демонстрирует направленность.
3. В списке хранятся идентификаторы **готовых объектов**. Процесс ищется по идентификатору объекта: `ProcessEngine.instanceOf(objectId)`.
4. Порядок идентификаторов в списке сохраняется и определяет порядок постановки сообщений в очередь.
5. Дубликаты в списке удаляются при загрузке с сохранением первого вхождения.
6. Отсутствующее имя связи эквивалентно пустому списку: `targets(name)` возвращает пустой неизменяемый список, `hasLink(name)` — `false`.
7. Существование объектов-адресатов при загрузке **не проверяется** (конфигурация считается корректной, §2.1 `task_3-1-1.md`). Ссылка на неизвестный объект ведёт себя как «процесс не запущен»: предикат ложен, доставка отклоняется с причиной.
8. Связи **не обязаны быть взаимными**: у `order-quick` два заказчика, при этом процесс `company-5` может быть вообще не запущен — это ключевая ситуация для демонстрации различия `all` и `any`.

### 2.3. Готовые объекты

| Объект | Класс | Значения | Связи | Назначение в демонстрации |
|---|---|---|---|---|
| `order-1` | `order` | `designation=ЗК-001`, `amount=5000` | `customer: [company-1]` | основной маршрут: отказ → успех → событие → завершение |
| `company-1` | `company` | `name=Заказчик № 1` | `orders: [order-1]` | проверка, одобрение, повторная проверка с событием |
| `order-2` | `order` | `designation=ЗК-002`, `amount=12000` | `customer: [company-2]` | второе взаимодействие, отмена заказа с событием |
| `company-2` | `company` | `name=Заказчик № 2` | `orders: [order-2]` | получатель `order_cancelled` вне подходящего состояния |
| `order-3` | `order` | `designation=ЗК-003`, `amount=900` | `customer: [company-3]` | цепочка из двух событий (FIFO) |
| `company-3` | `company` | `name=Заказчик № 3` | `orders: [order-3]` | порождает второе событие из обработчика |
| `order-multi` | `order` | `designation=ЗК-007`, `amount=50000` | `customer: [company-1, company-2]` | агрегатор `all` над **двумя** связанными процессами |
| `order-quick` | `order` | `designation=ЗК-008`, `amount=700` | `customer: [company-4, company-5]` | агрегатор `any` в ускоренном порядке (малая сумма) |
| `company-4` | `company` | `name=Заказчик № 4` | `orders: [order-quick]` | одобряет заказ; второй заказчик не запущен |
| `company-5` | `company` | `name=Заказчик № 5` | `orders: [order-quick]` | процесс **не запускается** → `all` ложно, `any` истинно |
| `order-heavy` | `order` | `designation=ЗК-004`, `amount=150000` | `customer: [company-1]` | отказ по `in_range` (150000 > 100000) |
| `order-unlinked` | `order` | `designation=ЗК-005`, `amount=300` | **нет** | отсутствие связи: предикат ложен; `emit` отклоняет переход |
| `order-orphan` | `order` | `designation=ЗК-006`, `amount=700` | `customer: [company-9]` | получатель события не запущен |
| `company-9` | `company` | `name=Заказчик № 9` | `orders: [order-orphan]` | процесс никогда не запускается |
| `cmp-*`, `itm-1` | `component`, `item` | как в 3-1-1 | нет | регрессия 3-1-1 |

### 2.4. Роли и пользователи

| Роль | Название | Пользователь | Где применяется |
|---|---|---|---|
| `developer`, `kb`, `to`, `omts`, `chief_designer` | роли 3-1-1 | `ivanov`, `petrov`, `sokolova`, `kuznetsov`, `sidorov` | без изменений |
| `manager` | Менеджер по заказам | `morozov` (Морозов М. М.) | `create_roles` и состояния процесса `order` |
| `inspector` | Проверяющий заказчика | `volkova` (Волкова В. В.) | `create_roles` и состояния процесса `company` |

Роли 3-1-1 сохранены полностью: регрессионный сценарий выполняется теми же пользователями. Новые пользователи введены отдельно, чтобы не менять права существующих.

Аутентификации нет: пользователь указан в команде. Для разрешения операции достаточно одной подходящей роли.

---

## 3. Процессы и их взаимодействие

### 3.1. Процесс заказа (`purchase_order`, класс `order`)

```mermaid
stateDiagram-v2
    state "Подготовка (preparing)" as preparing
    state "Готов к подтверждению (ready)" as ready
    state "Подтверждён (done)" as done
    state "Отменён (cancelled)" as cancelled
    [*] --> preparing
    preparing --> ready : submit — обычный порядок (все заказчики проверены и одобрили) или ускоренный (малая сумма и одобрил хотя бы один)
    ready --> done : confirm — все проверены, повторная проверка не назначена, либо ускоренный порядок
    ready --> preparing : return — вернуть на подготовку
    preparing --> cancelled : cancel / отправить order_cancelled
    ready --> preparing : событие customer_changed от заказчика
    done --> [*]
    cancelled --> [*]
```

| Состояние | Название | Роли | Особенности |
|---|---|---|---|
| `preparing` | Подготовка | `manager` | **начальное**, ровно одно |
| `ready` | Готов к подтверждению | `manager` | |
| `done` | Подтверждён | — | **конечное** |
| `cancelled` | Отменён | — | **конечное** |

| Действие | Название | Переход |
|---|---|---|
| `submit` | Передать заказ на подтверждение | `preparing → ready` |
| `confirm` | Подтвердить заказ | `ready → done` |
| `return` | Вернуть на подготовку | `ready → preparing` |
| `cancel` | Отменить заказ | `preparing → cancelled`, **emit** `order_cancelled` |

**Расширения относительно рис. 3 задания** (нужны для обязательных проверок §4 `task_3-1-2.md`):

* действие `cancel` и состояние `cancelled` — дают переход **без условия** с непустым `emit`, на котором видно правило «отсутствует связь `emit.to` → исходный переход отклоняется, событий нет» (`order-unlinked`);
* событие `order_cancelled` — даёт второе направление обмена (заказ → заказчик) и цепочку событий.

Переходы `submit`, `confirm`, `return` и событийный переход `customer_changed` воспроизводят рис. 3 без изменений.

### 3.2. Процесс заказчика (`company_verification`, класс `company`)

```mermaid
stateDiagram-v2
    state "Проверка заказчика (checking)" as checking
    state "Заказчик проверен (verified)" as verified
    [*] --> checking
    checking --> verified : approve — наименование задано
    verified --> checking : revise / отправить customer_changed
    verified --> checking : событие order_cancelled от заказа / отправить customer_changed
```

| Состояние | Название | Роли |
|---|---|---|
| `checking` | Проверка заказчика | `inspector` — **начальное** |
| `verified` | Заказчик проверен | `inspector` |

| Действие | Название | Переход | Условие |
|---|---|---|---|
| `approve` | Подтвердить проверку заказчика | `checking → verified` | `name_filled` |
| `revise` | Назначить повторную проверку | `verified → checking` | `orders_not_cancelled`, **emit** `customer_changed` |

Конечных состояний нет — как на рис. 3 задания.

### 3.3. Условия по связанным процессам

| Предикат | Связь | Поле | Оператор | Значение | Агрегатор | Смысл |
|---|---|---|---|---|---|---|
| `amount_valid` | — (параметр `amount`) | — | `in_range` | — | — | сумма в диапазоне 1…100000 |
| `small_amount` | — (параметр `amount`) | — | `<=` | `1000` | — | малая сумма — допустим ускоренный порядок |
| `customer_verified` | `customer` | `state` | `=` | `verified` | `all` | все заказчики в состоянии «проверен» |
| `customer_approved` | `customer` | `last_action` | `=` | `approve` | `all` | все заказчики последним действием одобрили |
| `quick_approved` | `customer` | `last_action` | `=` | `approve` | `any` | хотя бы один заказчик одобрил (ускоренный порядок) |
| `customer_revised` | `customer` | `last_action` | `=` | `revise` | `all` | все заказчики назначили повторную проверку |
| `name_filled` | — (параметр `name`) | — | `filled` | — | — | наименование заказчика задано |
| `orders_not_cancelled` | `orders` | `state` | `!=` | `cancelled` | `all` | ни один заказ фирмы не отменён |

В конфигурации присутствуют **оба** агрегатора (`all` и `any`), оба реализуются как заменяемые стратегии (§5.4).

### 3.4. Переходы и условия в ДНФ

**Заказ:**

| № | Из | Триггер | В | Условие (ДНФ) | Комментарий |
|---|---|---|---|---|---|
| 1 | `preparing` | `submit` | `ready` | `[[amount_valid, customer_verified, customer_approved], [amount_valid, small_amount, quick_approved]]` | согласование через условие: `all` или ускоренный `any` |
| 2 | `ready` | `confirm` | `done` | `[[amount_valid, customer_verified, not customer_revised], [amount_valid, small_amount, quick_approved]]` | `not` в первой группе, `any` во второй |
| 3 | `ready` | `return` | `preparing` | — | ручной возврат, без условия |
| 4 | `preparing` | `cancel` | `cancelled` | — | **emit** `order_cancelled` → связь `customer` |
| 5 | `ready` | `on_event customer_changed` (`source: customer`) | `preparing` | — | автоматическая реакция на событие |

Переход 1 реализует два законных основания:
* **обычный порядок** — сумма допустима, все заказчики проверены (агрегатор `all`) и все последним действием одобрили;
* **ускоренный порядок** — сумма допустима, она мала (`small_amount`) и хотя бы один заказчик одобрил (агрегатор `any`). Для `order-quick` этого достаточно, даже если второй связанный процесс не запущен: `all` ложен, а `any` истинен.

Та же пара групп используется в `confirm`; в первой группе дополнительно проверяется `not customer_revised` — заказчик не назначил повторную проверку. Обе группы относятся к **одному** переходу, поэтому одновременная истинность групп не является неоднозначностью.

> В демонстрационном сценарии группа `not customer_revised` избыточна: после `revise` событие `customer_changed` само возвращает заказ в `preparing`, где `confirm` недоступен. Условие оставлено как защитное правило «повторная проверка отменяет прежнее одобрение» и как обязательная демонстрация `not` внутри ДНФ; ДНФ не обязана быть минимальной.

**Заказчик:**

| № | Из | Триггер | В | Условие (ДНФ) | Комментарий |
|---|---|---|---|---|---|
| 1 | `checking` | `approve` | `verified` | `[[name_filled]]` | |
| 2 | `verified` | `revise` | `checking` | `[[orders_not_cancelled]]` | оператор `!=` по состоянию связанного процесса; **emit** `customer_changed` → связь `orders` |
| 3 | `verified` | `on_event order_cancelled` (`source: orders`) | `checking` | — | **emit** `customer_changed` → связь `orders` (цепочка) |

Неоднозначности внутри шаблонов нет: в каждом состоянии у каждого действия и у каждого события не более одного перехода, а группы ДНФ принадлежат одному переходу.

### 3.5. Сценарий обмена (последовательность)

```mermaid
sequenceDiagram
    autonumber
    actor M as morozov (manager)
    actor V as volkova (inspector)
    participant S as ProcessService
    participant E as ProcessEngine
    participant Q as Очередь FIFO (в ProcessEngine)

    M->>S: start order-1
    S->>E: start(user, order-1)
    V->>S: start company-1
    M->>S: action submit order-1
    S->>E: act(...)
    E-->>S: rejected (customer_verified = false)
    V->>S: action approve company-1
    Note over E: company-1: checking затем verified, lastAction = approve
    M->>S: action submit order-1
    E-->>S: accepted (preparing, затем ready)
    V->>S: action revise company-1
    Note over E: company-1: verified затем checking, lastAction = revise
    E->>Q: customer_changed (company-1, получатель order-1)
    Note over E: очередь обрабатывается сразу после шага источника
    Q->>E: deliver customer_changed
    Note over E: order-1: ready затем preparing (без команды менеджера)
    M->>S: action submit order-1 (повторная команда)
    E-->>S: accepted (preparing, затем ready)
```

Ключевые свойства:

* отказ зависимого перехода **не запоминается**: после изменения связанного процесса пользователь **повторяет** команду (шаги 3–5);
* событие доставляется **после** фиксации перехода источника и **до** возврата из `send`;
* получатель меняет состояние **без пользователя и без проверки ролей** — только по настроенному обработчику и допустимому источнику.

---

## 4. Конфигурация (YAML)

### 4.1. Размещение файлов и загрузка

| Файл | Содержимое |
|---|---|
| `config/classes.yaml` | классы `item`, `component` (3-1-1) + `order`, `company` |
| `config/objects.yaml` | объекты 3-1-1 + объекты §2.3 с полем `links` |
| `config/users.yaml` | роли и пользователи 3-1-1 + `manager`, `inspector` |
| `config/process.yaml` | шаблон 3-1-1 `component_catalog_entry` — **не изменяется** |
| `config/process_order.yaml` | шаблон `purchase_order` |
| `config/process_company.yaml` | шаблон `company_verification` |
| `config/demo.yaml` | блок команд 3-1-1 (без изменений) + блок взаимодействия |

**Правило обнаружения шаблонов.** `ConfigurationLoader.load(configDir)` читает `classes.yaml`, `users.yaml`, `objects.yaml`, затем **все** файлы каталога с именем по шаблону `process*.yaml`: сначала `process.yaml` (если существует), затем остальные в лексикографическом порядке имён. Каждый файл содержит **ровно один** шаблон по схеме §4.7. Все шаблоны регистрируются в одном `TemplateCatalog`; два шаблона на один класс → `ConfigurationException`.

Совместимость: если в каталоге только `process.yaml`, поведение полностью совпадает с 3-1-1.

### 4.2. `config/classes.yaml` — добавление классов

```yaml
  - id: order
    title: Заказ на поставку
    parameters:
      - id: designation
        title: Обозначение заказа
        type: string
      - id: amount
        title: Сумма заказа
        type: integer
        min: 1
        max: 100000
        default: 1

  - id: company
    title: Заказчик
    parameters:
      - id: name
        title: Наименование
        type: string
      - id: region
        title: Регион
        type: string
        default: "RU-SP"
```

Классы `item` и `component` остаются без изменений.

### 4.3. `config/objects.yaml` — связи

```yaml
  - id: order-1
    class: order
    values:
      designation: ЗК-001
      amount: 5000
    links:
      customer: [company-1]
  - id: company-1
    class: company
    values:
      name: Заказчик № 1
    links:
      orders: [order-1]

  - id: order-multi            # две связи customer: агрегатор all проверяет оба процесса
    class: order
    values:
      designation: ЗК-007
      amount: 50000
    links:
      customer: [company-1, company-2]

  - id: order-quick            # два заказчика; процесс company-5 не запускается
    class: order
    values:
      designation: ЗК-008
      amount: 700
    links:
      customer: [company-4, company-5]

  - id: company-4
    class: company
    values:
      name: Заказчик № 4
    links:
      orders: [order-quick]

  - id: company-5
    class: company
    values:
      name: Заказчик № 5
    links:
      orders: [order-quick]

  - id: order-unlinked         # связь customer не задана
    class: order
    values:
      designation: ЗК-005
      amount: 300

  - id: order-orphan
    class: order
    values:
      designation: ЗК-006
      amount: 700
    links:
      customer: [company-9]
```

Объекты 3-1-1 (`cmp-1`, `cmp-custom`, `cmp-heavy`, `cmp-undefined`, `cmp-explicit-null`, `itm-1`) сохраняются дословно, поле `links` у них отсутствует.

### 4.4. `config/users.yaml` — добавление ролей и пользователей

```yaml
roles:
  # ... роли 3-1-1 без изменений ...
  - id: manager
    title: Менеджер по заказам
  - id: inspector
    title: Проверяющий заказчика

users:
  # ... пользователи 3-1-1 без изменений ...
  - id: morozov
    name: Морозов М. М.
    roles: [manager]
  - id: volkova
    name: Волкова В. В.
    roles: [inspector]
```

### 4.5. `config/process_order.yaml`

```yaml
process: purchase_order
title: Подготовка заказа на поставку
class: order                  # шаблон привязан к ТОЧНОМУ классу
create_roles: [manager]

actions:
  - id: submit
    title: Передать заказ на подтверждение
  - id: confirm
    title: Подтвердить заказ
  - id: return
    title: Вернуть на подготовку
  - id: cancel
    title: Отменить заказ

# Ровно одно из полей parameter / class_id / process.
predicates:
  - id: amount_valid
    parameter: amount
    operator: in_range
  - id: small_amount             # малая сумма: допустим ускоренный порядок
    parameter: amount
    operator: '<='
    value: 1000
  - id: customer_verified       # условие по состоянию связанного процесса
    process: customer           # имя связи У ЭТОГО объекта
    field: state                # state | last_action
    operator: '='
    value: verified
    aggregate: all              # обязателен, all | any
  - id: customer_approved       # условие по последнему успешному действию
    process: customer
    field: last_action
    operator: '='
    value: approve
    aggregate: all
  - id: quick_approved          # стратегия any: достаточно одного одобрения
    process: customer
    field: last_action
    operator: '='
    value: approve
    aggregate: any
  - id: customer_revised        # отрицание в ДНФ: назначена повторная проверка
    process: customer
    field: last_action
    operator: '='
    value: revise
    aggregate: all

states:
  - id: preparing
    title: Подготовка
    initial: true
    roles: [manager]
  - id: ready
    title: Готов к подтверждению
    roles: [manager]
  - id: done
    title: Подтверждён
    final: true
  - id: cancelled
    title: Отменён
    final: true

# Условие: список дизъюнктов (ИЛИ), дизъюнкт — список предикатов (И), допускается "not <id>".
transitions:
  - from: preparing
    action: submit
    to: ready
    condition:
      - [amount_valid, customer_verified, customer_approved] # обычный порядок, all
      - [amount_valid, small_amount, quick_approved]         # ускоренный порядок, any
  - from: ready
    action: confirm
    to: done
    condition:
      - [amount_valid, customer_verified, not customer_revised]
      - [amount_valid, small_amount, quick_approved]
  - from: ready
    action: return
    to: preparing
  - from: preparing
    action: cancel
    to: cancelled
    emit:
      - event: order_cancelled
        to: customer            # имя связи У ИСТОЧНИКА (у заказа)
  - from: ready                 # событийный переход: без пользователя и ролей
    on_event: customer_changed
    source: customer            # имя связи У ПОЛУЧАТЕЛЯ (у заказа)
    to: preparing
```

### 4.6. `config/process_company.yaml`

```yaml
process: company_verification
title: Проверка заказчика
class: company
create_roles: [inspector]

actions:
  - id: approve
    title: Подтвердить проверку заказчика
  - id: revise
    title: Назначить повторную проверку

predicates:
  - id: name_filled
    parameter: name
    operator: filled
  - id: orders_not_cancelled
    process: orders            # связь фирмы на её заказы
    field: state
    operator: '!='
    value: cancelled
    aggregate: all

states:
  - id: checking
    title: Проверка заказчика
    initial: true
    roles: [inspector]
  - id: verified
    title: Заказчик проверен
    roles: [inspector]

transitions:
  - from: checking
    action: approve
    to: verified
    condition:
      - [name_filled]
  - from: verified
    action: revise
    to: checking
    condition:
      - [orders_not_cancelled]
    emit:
      - event: customer_changed
        to: orders              # адресаты выбираются у фирмы-источника
  - from: verified              # обработчик события от заказа
    on_event: order_cancelled
    source: orders              # допустимые отправители — из связи orders у фирмы
    to: checking
    emit:
      - event: customer_changed
        to: orders              # цепочка: сообщение уйдёт в конец очереди
```

### 4.7. Формальные схемы полей

**`objects.yaml`**

| Путь | Тип | Обяз. | Правило |
|---|---|---|---|
| `objects[].id` | string | да | уникален |
| `objects[].class` | string | да | id существующего класса |
| `objects[].values` | dict | нет | как в 3-1-1; `null` — допустимое явное значение |
| `objects[].links` | dict[string → list[string]] | нет | направленные связи; пропуск или `null` → пустой словарь; пустой список допустим; дубликаты удаляются; существование адресатов не проверяется |

**Шаблон процесса (`process*.yaml`) — дополнения к схеме 3-1-1**

| Путь | Тип | Обяз. | Правило |
|---|---|---|---|
| `predicates[].process` | string | ровно одно из трёх | имя связи у объекта; `parameter`, `class_id` и `process` взаимоисключающи |
| `predicates[].field` | `state` \| `last_action` | да при `process` | проверяемое поле связанного процесса |
| `predicates[].operator` | `=` \| `!=` | да при `process` | другие операторы → `ConfigurationException` |
| `predicates[].value` | scalar → string | да при `process` | идентификатор состояния или действия; сравнение строковое, с учётом регистра |
| `predicates[].aggregate` | `all` \| `any` | да при `process` | имя зарегистрированной стратегии; неизвестное имя → `ConfigurationException`; у предиката параметра/класса поле по-прежнему **запрещено** |
| `transitions[].action` | string | ровно одно из двух | id действия |
| `transitions[].on_event` | string | ровно одно из двух | имя события |
| `transitions[].source` | string | да при `on_event`; запрещено при `action` | имя связи **у получателя**, задающей допустимых отправителей |
| `transitions[].condition` | list[list[string]] | нет | ДНФ как в 3-1-1; допустим `not <id>` |
| `transitions[].emit` | list | нет | допустим и у `action`, и у `on_event` |
| `emit[].event` | string | да | имя события |
| `emit[].to` | string | да | имя связи **у источника**, из которой берутся получатели |

**Ошибки загрузки** (все — `ConfigurationException`, fail-fast, понятное сообщение):

* у предиката одновременно или ни одного из `parameter` / `class_id` / `process`;
* `process` без `field`, `operator`, `value` или `aggregate`;
* `field` ∉ {`state`, `last_action`}; `operator` ∉ {`=`, `!=`};
* неизвестное имя агрегатора;
* `aggregate` у предиката параметра или класса (правило 3-1-1: составность не реализована);
* у перехода одновременно `action` и `on_event`, либо ни одного;
* `source` без `on_event` или `on_event` без `source`;
* элемент `emit` без непустых `event` / `to`;
* два шаблона на один класс (в том числе в разных файлах);
* все ошибки структуры 3-1-1 (неизвестные ссылки, отсутствие начального состояния и т. д.).

### 4.8. `config/demo.yaml` — блок взаимодействия

Блок 3-1-1 (38 команд) сохраняется первым и выполняется без изменений, затем добавляется блок взаимодействия §9. Пользовательские команды — единственный внешний ввод; события в сценарии не указываются и не могут быть указаны.

```yaml
# ... 38 команд варианта 1 без изменений ...

# --- взаимодействие: заказ и проверка заказчика ---
  - {type: start,  user: morozov, object: order-1}
  - {type: start,  user: volkova, object: company-1}
  - {type: action, user: morozov, object: order-1,   action: submit}   # отказ: заказчик не проверен
  - {type: action, user: volkova, object: company-1, action: approve}
  - {type: action, user: morozov, object: order-1,   action: submit}   # повтор команды — успех
  - {type: action, user: morozov, object: order-1,   action: return}
  - {type: action, user: morozov, object: order-1,   action: submit}
  - {type: action, user: volkova, object: company-1, action: revise}   # событие customer_changed
  - {type: action, user: volkova, object: company-1, action: approve}
  - {type: action, user: morozov, object: order-1,   action: submit}
  - {type: action, user: morozov, object: order-1,   action: confirm}
  - {type: action, user: volkova, object: company-1, action: revise}   # доставка отклонена: заказ завершён
  - {type: action, user: morozov, object: order-1,   action: submit}
  # ... остальные шаги §9: order-heavy, order-unlinked, order-orphan,
  #     order-3/company-3 (цепочка), order-multi (all), order-quick (any), order-2
```

Схема `demo.yaml` не изменилась: `commands[]` с полями `type`, `user`, `object`, `action` (только для `action`).

---

## 5. Модель времени выполнения

### 5.1. Связи (`Obj.links`)

```
Obj
 ├ id, classId
 ├ values : Map<String, Object>          // параметры (как в 3-1-1)
 └ links  : Map<String, List<String>>    // имя связи → идентификаторы объектов
```

* `targets(name)` → неизменяемый список (пустой, если связи нет);
* `hasLink(name)` → `!targets(name).isEmpty()`;
* `links` заполняется при загрузке и далее **не меняется** (объекты неизменяемы).

### 5.2. Последнее успешное действие (`ProcessInstance.lastActionId`)

| Событие | `stateId` | `lastActionId` |
|---|---|---|
| `start` | начальное состояние | `null` |
| успешный пользовательский `action` | целевое состояние перехода | **id выполненного действия** |
| отказ (`rejected`) или ошибка (`error`) команды | не меняется | не меняется |
| успешная обработка события (`on_event`) | целевое состояние перехода | **не меняется** |
| отказ/ошибка доставки события | не меняется | не меняется |

`lastActionId` — «принятое решение» процесса. Сравнение с ним — единственный способ проверить решение связанного процесса; восстанавливать решение из истории не требуется.

### 5.3. Предикат связанного процесса

`LinkedProcessPredicate(linkName, field, operator, value, aggregate)`:

```
1. targets = obj.targets(linkName)
2. если obj == null или targets пуст  →  false            (до применения not)
3. для каждого targetId:
     snapshot = ctx.processes().snapshot(targetId)
     если snapshot отсутствует (процесс не запущен)  →  false
     если field == state:
         current = snapshot.stateId()
     иначе field == last_action:
         current = snapshot.lastActionId()
         если current == null  →  false                  (даже для оператора "!=")
     результат проверки = (operator "=" ? equal : !equal)
4. итог = aggregate.combine(результаты)   // all: все true; any: хотя бы один true
   // список результатов непуст: пустая связь отсечена на шаге 2,
   // поэтому «вакуумная истинность» all для пустого набора не возникает
```

Свойства, зафиксированные требованиями §2 `task_3-1-2.md`:

| Ситуация | `=` | `!=` | Пояснение |
|---|---|---|---|
| Связи нет / список пуст | `false` | `false` | весь предикат ложен, **в том числе** с `all`; `not` инвертирует итог → `true` |
| Процесс адресата не запущен | `false` | `false` | проверка выполняется отдельно для каждого объекта связи |
| Процесс запущен, `state` известен | сравнение | сравнение | состояние проверять можно сразу после `start` |
| Процесс запущен, `last_action == null` | `false` | `false` | решения ещё нет; **`!=` не является исключением** |
| `not <linked>` | инверсия итога | инверсия итога | отрицание применяется к **итоговому** результату агрегатора |

Сравнение `value` — точное строковое (`state`/`last_action` — идентификаторы из конфигурации). Неизвестный идентификатор состояния в `value` не является ошибкой загрузки (шаблоны разных классов независимы): сравнение просто даёт `false`.

Предикат **никогда не бросает** исключений из-за данных и не меняет состояние — это чистая функция от `Obj` и снимка связанных процессов.

### 5.4. Агрегаторы (Strategy)

```java
public interface Aggregate {
    String name();                          // "all" | "any"
    boolean combine(List<Boolean> results); // results непуст
}
```

| Имя | Класс | Семантика |
|---|---|---|
| `all` | `AllAggregate` | `true`, если проверку прошли **все** процессы по связи |
| `any` | `AnyAggregate` | `true`, если проверку прошёл **хотя бы один** процесс по связи |

`AggregateRegistry` — словарь «имя → стратегия», заполняется `standard()` (`all`, `any`). Выбор стратегии выполняется **по полю `aggregate` из конфигурации**; неизвестное имя → `ConfigurationException`. Игнорировать поле и всегда применять один алгоритм запрещено. Добавление новой стратегии — новый класс + регистрация, без изменения `ProcessEngine` и `LinkedProcessPredicate`.

> Отличие от 3-1-1: у путей состава `all` для пустого набора был **истинен**. У связи объектов пустой список всегда даёт **ложный** итог — так требует §2 `task_3-1-2.md`. Это разные предикаты с разными правилами; в Java-коде они не смешиваются.

### 5.5. Исходящие события (`emit`)

```yaml
emit:
  - event: customer_changed
    to: orders
```

Алгоритм для выбранного перехода источника:

1. **Предварительная проверка (до мутации).** Для каждого `emit`-элемента `obj.targets(emit.to)` должно быть **непустым**. Если хотя бы одна связь отсутствует или пуста — команда **отклоняется** (`rejected`), состояние не меняется, сообщения не создаются. Причина содержит имя связи.
2. **Фиксация перехода** (единственная мутация).
3. **Постановка сообщений.** Для каждого `emit`-элемента и каждого `recipientId` из `obj.targets(emit.to)` в **конец** очереди добавляется отдельное сообщение:

```
EventMessage {
  messageId          // "evt-…", уникальный
  eventName          // customer_changed
  sourceObjectId     // объект, чей переход выполнился
  recipientObjectId  // элемент списка связи
  commandId          // команда, породившая цепочку
  causedByEventId    // null, если порождено командой; иначе id родительского события
}
```

Порядок постановки: элементы `emit` в порядке объявления, получатели — в порядке списка связи. Проверка «есть ли у получателя запущенный процесс» **не** выполняется на шаге источника: такой отказ возникает при доставке.

### 5.6. Входящие событийные переходы (`on_event`, `source`)

```yaml
  - from: ready
    on_event: customer_changed
    source: customer
    to: preparing
```

Обработчик ищется в шаблоне класса **объекта-получателя**:

1. у получателя есть запущенный процесс, иначе отказ «процесс получателя не запущен»;
2. получатель не в конечном состоянии, иначе отказ «процесс получателя завершён»;
3. кандидаты — переходы с парой (`текущее состояние`, `on_event`);
4. **проверка источника:** `recipientObj.targets(transition.source)` должен содержать `sourceObjectId`. Иначе переход не годится; если после фильтрации кандидатов нет — отказ с причиной («у получателя отсутствует связь …» либо «отправитель … не входит в связь …»);
5. условие (`condition`, ДНФ) вычисляется **относительно объекта-получателя**;
6. ровно один подходящий переход → выполняется: меняется **только** `stateId`, `lastActionId` остаётся прежним; сообщения из `emit` этого перехода добавляются в конец очереди. Проверка непустоты `emit`-связи выполняется и здесь: если связь у получателя пуста, **доставка отклоняется** (состояние не меняется, событий нет), а уже выполненный переход источника не откатывается;
7. ноль подходящих → отказ; больше одного → **ошибка** неоднозначности. В обоих случаях получатель не меняется и новых сообщений нет.

Роли не проверяются: переход выполняется не от имени пользователя. Событие не является командой и в журнале команд не фигурирует.

### 5.7. Очередь и порядок доставки

* Очередь — `ArrayDeque<EventMessage>` в `ProcessEngine`, одна на приложение, в памяти.
* Команда `action`, успешно выполнившая переход, **сразу** обрабатывает очередь до пустоты и только затем возвращает результат. Следующая пользовательская команда начинается с пустой очереди.
* Обработка последовательная (FIFO): сообщение извлекается, доставляется, порождённые им сообщения добавляются в **хвост**.
* Отказ или ошибка доставки:
  * **не отменяет** уже выполненный переход источника;
  * **не мешает** доставке остальным получателям;
  * не порождает новых сообщений;
  * фиксируется отдельной записью журнала.
* Повторной доставки нет. После перезапуска очередь не восстанавливается.
* Защита от зацикливания: не более `MAX_DELIVERIES_PER_COMMAND = 1000` попыток на одну команду. При превышении остаток очереди отбрасывается, пишется запись события с `result: "error"` и причиной «превышен предел доставки событий (возможен цикл)». Демонстрационная цепочка завершается за два шага.

### 5.8. Порядок диагностики

**`start(user, object)`** — без изменений (пользователь → объект → точный шаблон класса → роль запуска → отсутствие процесса). `lastActionId` нового экземпляра — `null`.

**`act(user, object, action)`:**

1. пользователь существует;
2. процесс запущен;
3. объект существует;
4. шаблон класса найден;
5. состояние не конечное;
6. действие объявлено в шаблоне;
7. роль допустима в текущем состоянии;
8. кандидаты по паре (состояние, действие) непусты;
9. вычисление условий: `0` → `rejected`; `> 1` → `error` (неоднозначность); ровно `1` → дальше;
10. **проверка `emit`-связей** выбранного перехода (непустота у источника): провал → `rejected`, без мутации и без событий;
11. фиксация перехода: `stateId`, `lastActionId = actionId`;
12. постановка сообщений и обработка очереди (§5.7);
13. возврат `ActResult` (состояния до/после, `lastActionId`, id созданных сообщений, список доставок).

**`deliver(message)`** — шаги 1–7 §5.6. Отказ/ошибка доставки не прерывает обработку очереди и не влияет на результат команды.

Порядок зафиксирован для воспроизводимости тестов; задание порядок не регламентирует.

### 5.9. Результат для вызывающей стороны

```java
record CommandResult(CommandOutcome outcome,
                     String stateBefore, String stateAfter,
                     String reason, String message,
                     List<String> emittedEventIds,
                     List<EventDelivery> deliveries) { }
```

* `outcome` — исход **команды**; отказ или ошибка доставки события его **не меняют** (источник выполнен);
* `deliveries` — все попытки доставки, порождённые этой командой, в порядке FIFO; каждая содержит `outcome` доставки и причину;
* `ActResult` (пакет `fsm`) — внутренний результат `ProcessEngine.act` (состояния, `lastActionId`, id сообщений, доставки); `CommandResult` (пакет `command`) — внешний результат команды, который дополняет его исходом и сообщением. Один объект в другой не «заворачивается»: `ActionCommand` переносит поля `ActResult` в `CommandResult`;
* `Main` печатает строку команды (как в 3-1-1) и отдельные строки доставок:

```
[8] action volkova company-1 revise -> accepted | checking   (состояние: verified -> checking)
    event customer_changed company-1 -> order-1 -> accepted   (состояние: ready -> preparing)
[12] action volkova company-1 revise -> accepted | checking   (состояние: verified -> checking)
    event customer_changed company-1 -> order-1 -> rejected   (состояние: done -> done; процесс получателя завершён)
```

Строки доставок — только вывод, они ничего не меняют: журнал остаётся единственным источником истории.

---

## 6. Журналирование

### 6.1. Две разновидности записей

`ProcessService` — по-прежнему **единственная точка** записи: команда обрабатывается, затем пишется её запись, затем — записи всех доставок, вызванных этой командой, в порядке обработки.

| `entry_type` | Когда пишется | Ключевые поля |
|---|---|---|
| `command` | ровно одна на каждую команду (`start`/`action`), включая отказ и ошибку | `command`, `user`, `object`, `state_before`, `state_after`, `result`, `reason`, `command_id`, `emitted_events` |
| `event` | ровно одна на **каждую попытку** доставки: успех, отказ, ошибка | `event`, `event_id`, `command_id`, `caused_by_event`, `source`, `recipient`, `state_before`, `state_after`, `result`, `reason`, `emitted_events` |

Записи разных видов легко различить по `entry_type` и по наличию `command` / `recipient`.

### 6.2. Запись команды

```json
{"command":{"type":"action","user":"morozov","object":"order-1","action":"submit"},"user":"morozov","object":"order-1","state_before":"preparing","state_after":"preparing","result":"rejected","reason":"условие перехода не выполнено","entry_type":"command","command_id":"cmd-1f0c…","emitted_events":[]}
```

| Поле | Смысл |
|---|---|
| `command` | исходная команда: `type` (`start`/`action`), `user`, `object`, `action` (только для `action`) |
| `user`, `object` | из команды |
| `state_before` | состояние до обработки; `null`, если процесса не было |
| `state_after` | состояние после обработки; при отказе совпадает с `state_before` |
| `result` | `accepted` \| `rejected` \| `error` |
| `reason` | причина отказа/ошибки, `null` при успехе |
| `entry_type` | всегда `command` |
| `command_id` | уникальный идентификатор команды (`cmd-…`) — корень корреляции |
| `emitted_events` | id сообщений, **непосредственно** созданных переходом команды (может быть пустым) |

Семь полей 3-1-1 (`command` … `reason`) сохранены **по именам и по порядку** — существующие потребители журнала продолжают читать запись без изменений; `entry_type`, `command_id`, `emitted_events` добавлены **в конец** записи. Запись события (`entry_type: "event"`) начинается с `entry_type`, потому что у неё нет прежнего формата.

### 6.3. Запись события

```json
{"entry_type":"event","event":"customer_changed","event_id":"evt-8b21…","command_id":"cmd-3a77…","caused_by_event":null,"source":"company-1","recipient":"order-1","state_before":"ready","state_after":"preparing","result":"accepted","reason":null,"emitted_events":[]}
```

| Поле | Смысл |
|---|---|
| `entry_type` | всегда `event` |
| `event` | имя события |
| `event_id` | уникальный идентификатор сообщения (`evt-…`) |
| `command_id` | команда, породившая цепочку |
| `caused_by_event` | `null`, если сообщение создано переходом команды; иначе `event_id` сообщения, чья доставка его создала |
| `source`, `recipient` | идентификаторы объектов-источника и получателя |
| `state_before`, `state_after` | состояния **процесса получателя**; при отказе совпадают |
| `result` | `accepted` \| `rejected` \| `error` |
| `reason` | причина отказа/ошибки (непустая), `null` при успехе |
| `emitted_events` | id сообщений, созданных **этим** переходом-обработчиком (цепочка) |

### 6.4. Корреляция и трассировка

```
command_id  ──┬── запись команды (emitted_events: [E1, E2])
              ├── доставка E1 (caused_by_event = null, emitted_events: [E3])
              │        └── доставка E3 (caused_by_event = E1, emitted_events: [])
              └── доставка E2 (caused_by_event = null, …)
```

* Успех источника и отказ получателя — **две разные записи**: первая — `command` (или `event` родителя) с `result: accepted`, вторая — `event` с `result: rejected` и причиной.
* `command_id` — **идентификатор корреляции** (`correlationId`): он одинаков у команды и у всех доставок, порождённых её цепочкой, поэтому всю цепочку можно выбрать по одному значению.
* `event_id` — идентификатор конкретного сообщения; `caused_by_event` ссылается на `event_id` родителя, а не на команду.
* `emitted_events` + `caused_by_event` восстанавливают дерево порождения без дополнительных полей.

### 6.5. Требования к реализации журнала

* `JsonLinesLog` открывает файл в режиме перезаписи при старте и пишет по строке на запись с `flush()`.
* `MemoryLog` хранит `List<AuditEntry>`; в тестах подменяет файловый журнал без изменения обработчика.
* Порядок строк детерминирован: команда → её доставки в порядке FIFO.
* Запись всегда валидный JSON-объект в одной строке; `null`-поля допустимы.
* `result` использует имена `accepted` / `rejected` / `error` (как в 3-1-1).

---

## 7. Диаграммы классов программы

### 7.0. Пакеты и размещение новых классов

| Пакет | Классы | Что добавлено в 3-1-2 |
|---|---|---|
| `ru.etu.mopis` | `Main` | вывод строк доставок; идентификаторов предметной области нет |
| `ru.etu.mopis.config` | `ConfigurationLoader`, `ConditionCompiler`, `ApplicationModel` | чтение `links`, предикатов `process`, блоков `emit`, поиск `process*.yaml`, проверка имён агрегаторов |
| `ru.etu.mopis.type` | `ParamType`, `Param`, `ObjectClass`, `ClassRegistry`, `Obj`, `ObjectRepository` | `Obj.links`, `targets`, `hasLink` |
| `ru.etu.mopis.user` | `User`, `UserDirectory` | без изменений |
| `ru.etu.mopis.fsm` | `State`, `ActionDef`, `Transition`, `TransitionRule`, `EventTransition`, `EmitSpec`, `StateMachine`, `TemplateCatalog`, `ProcessInstance`, `ProcessEngine` | событийные переходы, `emit`, `lastActionId`, FIFO-очередь, `ActResult` |
| `ru.etu.mopis.event` | `EventMessage`, `EventDelivery`, `EventQueue` | очередь сообщений и результат доставки |
| `ru.etu.mopis.expr` | `Expression`, `Or`, `And`, `Not`, `Always`, `ParamPredicate`, `ClassPredicate`, `LinkedProcessPredicate`, `EvalContext` | `LinkedProcessPredicate`, `ProcessLookup` в контексте |
| `ru.etu.mopis.aggregate` | `Aggregate`, `AllAggregate`, `AnyAggregate`, `AggregateRegistry` | Strategy агрегирования результатов по связи |
| `ru.etu.mopis.command` | `Command`, `StartCommand`, `ActionCommand`, `CommandMessage`, `CommandResult`, `ProcessService` | `command_id`, публикация записей событий |
| `ru.etu.mopis.audit` | `AuditLog`, `AuditEntry`, `CommandEntry`, `EventEntry`, `EntryType`, `JsonLinesLog`, `MemoryLog` | две разновидности записей |
| `ru.etu.mopis.error` | `CommandOutcome`, `CommandException`, `RejectedException`, `AmbiguousTransitionException`, `ConfigurationException` | без изменений |

### 7.1. Данные, шаблон, экземпляр и события

```mermaid
classDiagram
    direction TB

    class Obj {
        +id : String
        +classId : String
        +values : Map~String,Object~
        +links : Map~String,List~
        +value(paramId) Object
        +targets(linkName) List~String~
        +hasLink(linkName) boolean
    }

    class ObjectClass {
        +id : String
        +title : String
        +parentId : optional String
        +ownParams : Map~Param~
    }

    class ClassRegistry {
        +params(classId) Map~Param~
        +isInstanceOf(classId, targetClassId) boolean
        +param(classId, paramId) optional Param
    }

    class Param {
        +id : String
        +title : String
        +type : ParamType
        +min : optional BigDecimal
        +max : optional BigDecimal
        +defaultValue : optional Object
        +hasDefault : boolean
        +coerce(raw) Object
    }

    class ObjectRepository {
        +require(id) Obj
        +find(id) optional Obj
        +all() List~Obj~
    }

    class StateMachine {
        +processId : String
        +classId : String
        +createRoles : Set~String~
        +states : Map~State~
        +actions : Map~ActionDef~
        +transitions : List~Transition~
        +eventTransitions : List~EventTransition~
        +actionTable : Map~Transitions~
        +eventTable : Map~EventTransitions~
        +initialState() State
        +transitionsFrom(stateId, actionId) List~Transition~
        +eventTransitionsFrom(stateId, eventName) List~EventTransition~
    }

    class State {
        +id : String
        +initial : boolean
        +final : boolean
        +roles : Set~String~
        +allows(user) boolean
    }

    class ActionDef {
        +id : String
        +title : String
    }

    class TransitionRule {
        <<interface>>
        +sourceId : String
        +targetId : String
        +condition : Expression
        +emissions : List~EmitSpec~
        +isApplicable(obj, ctx) boolean
    }

    class Transition {
        +actionId : String
        +isApplicable(obj, ctx) boolean
    }

    class EventTransition {
        +eventName : String
        +sourceLinkId : String
        +allowsSender(recipientObj, sourceId) boolean
        +isApplicable(obj, ctx) boolean
    }

    class EmitSpec {
        +eventName : String
        +linkName : String
    }

    class ProcessInstance {
        +objectId : String
        +classId : String
        +processId : String
        +stateId : String
        +lastActionId : optional String
        +applyUserAction(targetStateId, actionId) void
        +applyEvent(targetStateId) void
    }

    class EventMessage {
        +messageId : String
        +eventName : String
        +sourceObjectId : String
        +recipientObjectId : String
        +commandId : String
        +causedByEventId : optional String
    }

    class EventDelivery {
        +eventId : String
        +eventName : String
        +commandId : String
        +causedByEventId : optional String
        +sourceObjectId : String
        +recipientObjectId : String
        +stateBefore : optional String
        +stateAfter : optional String
        +outcome : CommandOutcome
        +reason : optional String
        +emittedEventIds : List~String~
    }

    class ProcessSnapshot {
        +objectId : String
        +stateId : String
        +lastActionId : optional String
    }

    class ActResult {
        +stateBefore : optional String
        +stateAfter : String
        +lastActionId : optional String
        +emittedEventIds : List~String~
        +deliveries : List~EventDelivery~
    }

    class ProcessEngine {
        -classes : ClassRegistry
        -objects : ObjectRepository
        -users : UserDirectory
        -templates : TemplateCatalog
        -running : Map~ProcessInstance~
        -queue : Deque~EventMessage~
        +start(user, objectId) ProcessInstance
        +act(user, objectId, actionId) ActResult
        +snapshot(objectId) optional ProcessSnapshot
        +pendingEvents() int
        +stateOf(objectId) optional String
        -deliver(message) EventDelivery
        -drainQueue(commandId) List~EventDelivery~
    }

    class TemplateCatalog {
        +register(machine) void
        +forClass(classId) optional StateMachine
        +requireForClass(classId) StateMachine
        +all() Map~StateMachine~
    }

    Obj "0..*" o-- "1" ObjectClass : тип объекта
    Obj "0..*" --> "0..*" Obj : links (направленные связи)
    ObjectClass "0..*" --> "0..1" ObjectClass : parent
    ObjectClass "1" *-- "0..*" Param : собственные параметры
    ClassRegistry "1" o-- "0..*" ObjectClass : объединяет описания
    ObjectRepository "1" o-- "0..*" Obj : загруженные объекты
    TemplateCatalog "1" o-- "0..*" StateMachine : не более одного на класс
    StateMachine "1" *-- "1..*" State : состояния
    StateMachine "1" *-- "1..*" ActionDef : действия
    StateMachine "1" *-- "0..*" Transition : переходы по действиям
    StateMachine "1" *-- "0..*" EventTransition : переходы по событиям
    Transition ..|> TransitionRule
    EventTransition ..|> TransitionRule
    Transition "1" *-- "0..*" EmitSpec : исходящие события
    EventTransition "1" *-- "0..*" EmitSpec : исходящие события
    ProcessEngine "1" --> "0..*" ProcessInstance : запущенные процессы
    ProcessInstance "0..*" --> "1" Obj : объект по objectId
    ProcessInstance "0..*" --> "1" StateMachine : шаблон по classId
    ProcessEngine "1" --> "0..*" EventMessage : очередь FIFO
    ProcessEngine ..> ActResult : возвращает
    ActResult "1" *-- "0..*" EventDelivery : попытки доставки
    EventDelivery ..> EventMessage : результат доставки
```

**Пояснения:**

* `Obj` **агрегирует** описание типа и **ссылается** на другие объекты через `links`; обратные связи автоматически не создаются. Параметр-состав 3-1-1 и `links` — разные механизмы: первый описывается в классе, второй задаётся у готового объекта и не является параметром.
* `StateMachine` **владеет** состояниями, действиями, переходами по действиям и переходами по событиям (композиция) и **не хранит** текущее состояние.
* `TransitionRule` — общий контракт двух видов переходов: исходное состояние, целевое состояние, условие, список `emit`. `Transition` добавляет `actionId`, `EventTransition` — `eventName` и `sourceLinkId`.
* `ProcessInstance` — единственный носитель изменяемого состояния процесса: `stateId` и `lastActionId`. Мутации выполняются только методами `applyUserAction` (состояние + последнее действие) и `applyEvent` (только состояние).
* `EventMessage` — элемент очереди, `EventDelivery` — результат одной попытки доставки (используется и для журнала).

### 7.2. Интерпретатор, стратегии, команды, журнал и загрузка

```mermaid
classDiagram
    direction TB

    class Expression {
        <<interface>>
        +eval(obj, ctx) boolean
    }

    class Or
    class And
    class Not
    class Always
    class ParamPredicate {
        +paramId : String
        +operator : String
        +operand : optional Object
    }
    class ClassPredicate {
        +targetClassId : String
    }
    class LinkedProcessPredicate {
        +linkName : String
        +field : String
        +operator : String
        +value : String
        +aggregate : Aggregate
    }

    class Aggregate {
        <<interface>>
        +name() String
        +combine(results) boolean
    }
    class AllAggregate
    class AnyAggregate
    class AggregateRegistry {
        +standard() AggregateRegistry
        +require(name) Aggregate
        +names() Set~String~
    }

    class ProcessLookup {
        <<interface>>
        +snapshot(objectId) optional ProcessSnapshot
    }
    class EvalContext {
        +classes : ClassRegistry
        +objects : ObjectRepository
        +processes : ProcessLookup
    }

    class ProcessSnapshot {
        +stateId : String
        +lastActionId : optional String
    }
    class ProcessEngine {
        +act(user, objectId, actionId) ActResult
    }
    class ActResult {
        +deliveries : List~EventDelivery~
    }

    class Command {
        <<interface>>
        +execute() CommandResult
    }
    class StartCommand
    class ActionCommand
    class CommandMessage {
        +type : String
        +userId : String
        +objectId : String
        +actionId : optional String
    }
    class CommandResult {
        +outcome : CommandOutcome
        +stateBefore : optional String
        +stateAfter : optional String
        +reason : optional String
        +message : String
        +emittedEventIds : List~String~
        +deliveries : List~EventDelivery~
    }

    class ProcessService {
        -engine : ProcessEngine
        -audit : AuditLog
        +send(message) CommandResult
        -publish(result, commandId) void
    }

    class AuditLog {
        <<interface>>
        +write(entry) void
    }
    class AuditEntry {
        <<interface>>
        +entryType() EntryType
        +userId() String
        +objectId() String
        +actionId() String
        +stateBefore() String
        +stateAfter() String
        +result() CommandOutcome
        +reason() String
        +emittedEventIds() List~String~
    }
    class CommandEntry {
        +commandType : String
        +commandId : String
    }
    class EventEntry {
        +eventName : String
        +eventId : String
        +commandId : String
        +causedByEventId : optional String
        +sourceObjectId : String
        +recipientObjectId : String
    }
    class EntryType {
        <<enumeration>>
        COMMAND
        EVENT
    }
    class JsonLinesLog
    class MemoryLog

    class ConfigurationLoader {
        +load(configDir) ApplicationModel
    }
    class ConditionCompiler {
        +compile(condition) Expression
    }
    class ApplicationModel {
        +classes : ClassRegistry
        +objects : ObjectRepository
        +users : UserDirectory
        +templates : TemplateCatalog
    }
    class Main {
        +main(args) void
        +runScript(commands) void
    }

    Or ..|> Expression
    And ..|> Expression
    Not ..|> Expression
    Always ..|> Expression
    ParamPredicate ..|> Expression
    ClassPredicate ..|> Expression
    LinkedProcessPredicate ..|> Expression

    AllAggregate ..|> Aggregate
    AnyAggregate ..|> Aggregate
    AggregateRegistry "1" o-- "1..*" Aggregate : имя и стратегия
    LinkedProcessPredicate "0..*" --> "1" Aggregate : стратегия из конфигурации
    LinkedProcessPredicate ..> EvalContext : снимки связанных процессов
    ParamPredicate ..> EvalContext : значение и описание параметра
    ClassPredicate ..> EvalContext : принадлежность классу
    EvalContext "1" --> "1" ProcessLookup : поиск запущенных процессов
    ProcessLookup ..> ProcessSnapshot : снимок состояния и решения
    ProcessEngine ..|> ProcessLookup

    StartCommand ..|> Command
    ActionCommand ..|> Command
    ActionCommand ..> ActResult : результат act
    ProcessService "1" --> "1" AuditLog : внедрённый журнал
    ProcessService ..> CommandMessage : разбирает
    ProcessService ..> CommandEntry : пишет запись команды
    ProcessService ..> EventEntry : пишет запись каждой доставки
    Command ..> CommandResult
    CommandResult "1" *-- "0..*" EventDelivery

    JsonLinesLog ..|> AuditLog
    MemoryLog ..|> AuditLog
    AuditEntry <|.. CommandEntry
    AuditEntry <|.. EventEntry
    AuditEntry --> EntryType

    ConfigurationLoader ..> ConditionCompiler
    ConfigurationLoader ..> AggregateRegistry : проверяет имена агрегаторов
    ConfigurationLoader ..> ApplicationModel
    ConditionCompiler ..> Expression : строит дерево ДНФ
    ConfigurationLoader ..> LinkedProcessPredicate : создаёт предикаты связей
    Main ..> ConfigurationLoader
    Main ..> ProcessService
    Main ..> JsonLinesLog
```

**Пояснения:**

* `EvalContext` получает **третий** компонент — `ProcessLookup`. `ProcessEngine` реализует этот интерфейс, поэтому интерпретатор не зависит от конкретного движка и не имеет доступа к мутациям.
* `ProcessSnapshot` — неизменяемый снимок (`stateId`, `lastActionId`); предикат не может изменить процесс.
* `AuditEntry` — `sealed`-интерфейс с общими полями; `CommandEntry` и `EventEntry` — записи разных видов. Поля, неприменимые к виду записи, равны `null`; это сохраняет единый тип для `MemoryLog` и существующих проверок 3-1-1.
* `ProcessService` создаёт `commandId`, пишет запись команды и **затем** по одной записи на каждую доставку из `CommandResult.deliveries()`.

### 7.3. Изменения существующих классов и совместимость

| Класс | Изменение | Совместимость |
|---|---|---|
| `Obj` | добавлено `links`, `targets(name)`, `hasLink(name)` | конструктор `(id, classId, values)` сохранён → пустые связи |
| `ProcessInstance` | добавлено `lastActionId`, `applyUserAction`, `applyEvent` | конструктор `(objectId, classId, processId, stateId)` сохранён → `lastActionId = null` |
| `Transition` | добавлен список `emissions` | конструктор из 4 аргументов сохранён → пустой список |
| `StateMachine` | добавлены событийные переходы и `eventTransitionsFrom` | индексирование по действиям не меняется |
| `EvalContext` | третий компонент `ProcessLookup` | конструктор из 2 аргументов сохранён → `ProcessLookup.NONE` (все предикаты связей ложны) |
| `ProcessEngine` | очередь, `act` возвращает `ActResult`, реализует `ProcessLookup` | `start`, `stateOf`, `instanceOf` без изменений |
| `CommandResult` | добавлены `emittedEventIds`, `deliveries` | канонический конструктор из 5 аргументов сохранён |
| `AuditEntry` | стал `sealed`-интерфейсом | методы `commandType`, `userId`, `objectId`, `actionId`, `stateBefore`, `stateAfter`, `result`, `reason` сохранены |
| `ConfigurationLoader` | связи, предикаты связей, `emit`/`on_event`, поиск нескольких `process*.yaml` | конфигурация из одного `process.yaml` грузится как раньше |
| `ConditionCompiler` | без изменений | работает с расширенным словарём предикатов |
| `Main` | печатает строки доставленных событий | идентификаторов предметной области по-прежнему нет |

### 7.4. Путь обработки команды

```
Main → CommandMessage{type,user,object,action}
   ↓
ProcessService.send(message)
   ├─ commandId = "cmd-" + UUID
   ├─ command = StartCommand | ActionCommand
   ├─ result  = command.execute()
   │     └─ ProcessEngine.start / act
   │           ├─ … проверки и выбор единственного перехода (§5.8)
   │           ├─ precheck emit-связей → commit → enqueue
   │           └─ drainQueue → List<EventDelivery>
   ├─ audit.write(CommandEntry(…, commandId, emittedEventIds))
   └─ for delivery in result.deliveries(): audit.write(EventEntry(…, commandId, causedByEventId))
```

### 7.5. Путь события

```
deliver(msg):
  1. instance получателя?            нет → rejected
  2. текущее состояние, final?       да  → rejected
  3. eventTransitionsFrom(state, msg.eventName)?  пусто → rejected
  4. sourceLink получателя содержит msg.sourceObjectId?  нет → rejected
  5. condition.eval(recipientObj, ctx):  0 → rejected | >1 → error | 1 → commit
  6. commit: applyEvent(target)   // lastActionId не меняется
  7. enqueue emit-сообщения в хвост очереди (causedByEventId = msg.messageId)
  8. вернуть EventDelivery (stateBefore/stateAfter, outcome, reason, emittedEventIds)
```

---

## 8. Регрессия: сохранение функциональности 3-1-1

Шаблон `component_catalog_entry` (`config/process.yaml`) и объекты `cmp-*`/`itm-1` не изменяются. Его диаграмма и правила остаются прежними:

```mermaid
stateDiagram-v2
    [*] --> declared
    declared --> editing : declare
    editing --> review_kb : submit
    review_kb --> editing : return_kb
    review_kb --> review_to : approve_kb
    review_to --> editing : return_to
    review_to --> suppliers : approve_to
    suppliers --> permission : find_suppliers
    suppliers --> requirements : no_production
    requirements --> requirements : supplier_refused
    requirements --> permission : supplier_agreed
    permission --> allowed : allow
    permission --> forbidden : forbid
    allowed --> permission : confirm_allow
    forbidden --> permission : confirm_forbid
```

| Что проверяется | Ожидание |
|---|---|
| Наследование и переопределение `mass` (250 у `component`, 1000 у `item`) | `cmp-heavy` (`mass=320`) не проходит `mass_in_range` → `submit` отклонён |
| `default` и явный `null` | `cmp-undefined`: `mass=0.5`; `cmp-explicit-null`: `suppliers_count=null` → `has_suppliers` ложно |
| Предикат класса `is_item` | истинен для `component` как подкласса `item` |
| Шаблон только для точного класса | `start` для `itm-1` (класс `item`) отклонён |
| Роли, ДНФ, `not`, `in_range`, неоднозначность | без изменений |
| Журнал | на каждую команду одна запись `entry_type: "command"`; первые семь полей — прежние `command`, `user`, `object`, `state_before`, `state_after`, `result`, `reason` |
| `lastActionId` | у процессов `component` заполняется успешными действиями, но ни один предикат его не использует — поведение не меняется |

Дополнительно: отсутствие поля `links` у объекта не ломает загрузку, а предикаты связей, если бы они появились в шаблоне `component`, давали бы `false` (связей нет).

**Единственная необходимая правка существующего теста 3-1-1.** Проверка «порядок полей записи равен ровно семи полям» (`AuditLogTest.jsonLinesLogFormat`) должна стать проверкой «**первые** семь полей совпадают с прежним набором»: после `reason` в записи команды следуют `entry_type`, `command_id`, `emitted_events`. Проверки `state_before`, `state_after`, `result`, `reason`, числа строк и поведения отказов не меняются. Это расширение формата, а не изменение семантики прежних полей.

---

## 9. Демонстрационный сценарий

Блок 3-1-1 (38 команд, §8) выполняется первым без изменений. Ниже — блок взаимодействия. «До → после» — значения `state_before` → `state_after`; в колонке «События» — попытки доставки, порождённые командой.

| № | Пользователь | Объект | Команда | Результат | До → после | События / пояснение |
|:-:|---|---|---|---|---|---|
| 1 | morozov | order-1 | start | accepted | null → preparing | `last_action = null` |
| 2 | volkova | company-1 | start | accepted | null → checking | |
| 3 | morozov | order-1 | submit | rejected | preparing → preparing | `customer_verified` ложно (checking), `customer_approved` ложно (`last_action` пуст) |
| 4 | volkova | company-1 | approve | accepted | checking → verified | `last_action = approve` |
| 5 | morozov | order-1 | submit | accepted | preparing → ready | **повтор команды после изменения связанного процесса** |
| 6 | morozov | order-1 | return | accepted | ready → preparing | ручной возврат, без условия; `last_action = return` |
| 7 | morozov | order-1 | submit | accepted | preparing → ready | |
| 8 | volkova | company-1 | revise | accepted | verified → checking | `last_action = revise`; **emit** `customer_changed` → `order-1` |
| 8.1 | — | order-1 | (событие `customer_changed`) | accepted | ready → preparing | автоматический переход, `last_action` не меняется |
| 9 | volkova | company-1 | approve | accepted | checking → verified | `last_action = approve` |
| 10 | morozov | order-1 | submit | accepted | preparing → ready | |
| 11 | morozov | order-1 | confirm | accepted | ready → done | **результат процесса**, `last_action = confirm` |
| 12 | volkova | company-1 | revise | accepted | verified → checking | источник зафиксирован; **emit** `customer_changed` → `order-1` |
| 12.1 | — | order-1 | (событие `customer_changed`) | **rejected** | done → done | «процесс получателя завершён»; источник **не откатывается** |
| 13 | morozov | order-1 | submit | rejected | done → done | из конечного состояния действия не выполняются |
| 14 | morozov | order-heavy | start | accepted | null → preparing | |
| 15 | morozov | order-heavy | submit | rejected | preparing → preparing | `amount = 150000` вне диапазона 1…100000 |
| 16 | morozov | order-unlinked | start | accepted | null → preparing | |
| 17 | morozov | order-unlinked | submit | rejected | preparing → preparing | связи `customer` нет → предикат ложен |
| 18 | morozov | order-unlinked | cancel | rejected | preparing → preparing | **emit**: связи `customer` нет → переход отклонён, событий нет |
| 19 | morozov | order-orphan | start | accepted | null → preparing | |
| 20 | morozov | order-orphan | submit | rejected | preparing → preparing | процесс `company-9` не запущен → предикат ложен |
| 21 | morozov | order-orphan | cancel | accepted | preparing → cancelled | **emit** `order_cancelled` → `company-9` |
| 21.1 | — | company-9 | (событие `order_cancelled`) | **rejected** | null → null | «процесс получателя не запущен»; заказ остаётся `cancelled` |
| 22 | morozov | order-3 | start | accepted | null → preparing | |
| 23 | volkova | company-3 | start | accepted | null → checking | |
| 24 | volkova | company-3 | approve | accepted | checking → verified | |
| 25 | morozov | order-3 | cancel | accepted | preparing → cancelled | **emit** `order_cancelled` → `company-3` |
| 25.1 | — | company-3 | (событие `order_cancelled`) | accepted | verified → checking | обработчик выполнен, `last_action` остаётся `approve`; **emit** `customer_changed` → `order-3` (в **хвост** очереди) |
| 25.2 | — | order-3 | (событие `customer_changed`) | **rejected** | cancelled → cancelled | цепочка завершается: получатель в конечном состоянии |
| 26 | morozov | order-multi | start | accepted | null → preparing | |
| 27 | morozov | order-multi | submit | rejected | preparing → preparing | `customer = [company-1, company-2]`: `company-2` не запущен → `all` ложно; сумма 50000 > `small_amount`, поэтому ускоренная группа тоже ложна |
| 28 | volkova | company-1 | approve | accepted | checking → verified | |
| 29 | morozov | order-multi | submit | rejected | preparing → preparing | `company-2` не запущен → `all` ложно; сумма велика → вторая группа ложна |
| 30 | volkova | company-2 | start | accepted | null → checking | |
| 31 | volkova | company-2 | approve | accepted | checking → verified | |
| 32 | morozov | order-multi | submit | accepted | preparing → ready | оба связанных процесса проверены и одобрили — сработала первая группа (`all`) |
| 33 | morozov | order-quick | start | accepted | null → preparing | `amount = 700` → `small_amount` истинно |
| 34 | morozov | order-quick | submit | rejected | preparing → preparing | `company-4` и `company-5` не запущены → `all` и `any` ложны |
| 35 | volkova | company-4 | start | accepted | null → checking | |
| 36 | volkova | company-4 | approve | accepted | checking → verified | `last_action = approve` |
| 37 | morozov | order-quick | submit | accepted | preparing → ready | **вторая группа (`any`)**: `company-5` не запущен (`all` ложно), но `company-4` одобрил |
| 38 | morozov | order-2 | start | accepted | null → preparing | |
| 39 | morozov | order-2 | submit | accepted | preparing → ready | |
| 40 | volkova | company-2 | revise | accepted | verified → checking | **emit** `customer_changed` → `company-2.orders = [order-2]` (в `order-multi` сообщение не уходит — связи направленные) |
| 40.1 | — | order-2 | (событие `customer_changed`) | accepted | ready → preparing | |
| 41 | morozov | order-2 | cancel | accepted | preparing → cancelled | **emit** `order_cancelled` → `company-2` |
| 41.1 | — | company-2 | (событие `order_cancelled`) | **rejected** | checking → checking | в состоянии `checking` нет обработчика `order_cancelled`; источник не откатывается |

Итог: **41 команда** — 32 принятых, 9 отклонённых; **7 записей событий** (3 принятых, 4 отклонённых). Всего 48 строк журнала: 41 запись `command` + 7 записей `event`.

### 9.1. Фрагмент `logs/audit.jsonl`

```json
{"command":{"type":"action","user":"morozov","object":"order-1","action":"submit"},"user":"morozov","object":"order-1","state_before":"preparing","state_after":"preparing","result":"rejected","reason":"условие перехода не выполнено","entry_type":"command","command_id":"cmd-1f0c0a2e","emitted_events":[]}
{"command":{"type":"action","user":"volkova","object":"company-1","action":"revise"},"user":"volkova","object":"company-1","state_before":"verified","state_after":"checking","result":"accepted","reason":null,"entry_type":"command","command_id":"cmd-7b31d5c4","emitted_events":["evt-2a90"]}
{"entry_type":"event","event":"customer_changed","event_id":"evt-2a90","command_id":"cmd-7b31d5c4","caused_by_event":null,"source":"company-1","recipient":"order-1","state_before":"ready","state_after":"preparing","result":"accepted","reason":null,"emitted_events":[]}
{"command":{"type":"action","user":"morozov","object":"order-unlinked","action":"cancel"},"user":"morozov","object":"order-unlinked","state_before":"preparing","state_after":"preparing","result":"rejected","reason":"связь customer для emit order_cancelled отсутствует или пуста","entry_type":"command","command_id":"cmd-40b2f7aa","emitted_events":[]}
{"command":{"type":"action","user":"morozov","object":"order-orphan","action":"cancel"},"user":"morozov","object":"order-orphan","state_before":"preparing","state_after":"cancelled","result":"accepted","reason":null,"entry_type":"command","command_id":"cmd-9e55c1d3","emitted_events":["evt-6c14"]}
{"entry_type":"event","event":"order_cancelled","event_id":"evt-6c14","command_id":"cmd-9e55c1d3","caused_by_event":null,"source":"order-orphan","recipient":"company-9","state_before":null,"state_after":null,"result":"rejected","reason":"процесс получателя не запущен","emitted_events":[]}
{"command":{"type":"action","user":"morozov","object":"order-3","action":"cancel"},"user":"morozov","object":"order-3","state_before":"preparing","state_after":"cancelled","result":"accepted","reason":null,"entry_type":"command","command_id":"cmd-b18e0d41","emitted_events":["evt-5f37"]}
{"entry_type":"event","event":"order_cancelled","event_id":"evt-5f37","command_id":"cmd-b18e0d41","caused_by_event":null,"source":"order-3","recipient":"company-3","state_before":"verified","state_after":"checking","result":"accepted","reason":null,"emitted_events":["evt-8d02"]}
{"entry_type":"event","event":"customer_changed","event_id":"evt-8d02","command_id":"cmd-b18e0d41","caused_by_event":"evt-5f37","source":"company-3","recipient":"order-3","state_before":"cancelled","state_after":"cancelled","result":"rejected","reason":"процесс получателя завершён","emitted_events":[]}
```

Точные тексты `reason` спецификацией не фиксируются (кроме требований «понятно» и «непусто»); тесты проверяют `entry_type`, `result`, `state_before`, `state_after`, наличие причины у отказов и корреляцию `command_id` / `event_id` / `caused_by_event`.

### 9.2. Запуск

```bash
mvn clean compile
mvn exec:java                                   # выполняет config/demo.yaml, пишет logs/audit.jsonl
mvn exec:java -Dexec.args="start morozov order-1"
mvn test
```

---

## 10. Обязательные тестовые сценарии (для `tester-qa`)

Тесты используют `MemoryLog` (без файла) и `JsonLinesLog` с временным файлом (`@TempDir`); состояние проверяется через `ProcessEngine.stateOf(...)`, решение — через снимок экземпляра. Все сценарии 3-1-1 сохраняются как регрессия.

| ID | Сценарий | Вход | Ожидание |
|---|---|---|---|
| T1 | Условие по состоянию связанного процесса | `order-1` + `company-1`; `submit` при `checking` | `rejected`, `preparing`, причина непустая |
| T2 | Условие по последнему действию, повтор команды | после `approve` повторить `submit` | `accepted`, `ready`; `last_action` заказчика `= approve` |
| T3 | `last_action == null` | `submit` при запущенном заказчике без действий | `rejected`; отдельно проверить, что `!=` при `null` тоже `false` (временная конфигурация с `operator: '!='`) |
| T4 | Пустая и отсутствующая связь | `order-unlinked`, `submit` | `rejected`, `false` для `all` и `any`; `not` даёт `true` |
| T5 | Незапущенный связанный процесс | `order-orphan` без процесса `company-9` | `rejected`, состояние не изменилось |
| T6 | Агрегатор `all` над двумя связями | `order-multi` (`customer = [company-1, company-2]`), второй процесс не запущен | `rejected`; после `approve` у обоих — `accepted` |
| T7 | Агрегатор `any` на той же связи | `order-quick` (`amount=700`, `customer = [company-4, company-5]`), запущен только `company-4` и одобрил | `customer_verified`/`customer_approved` (`all`) ложны, `quick_approved` (`any`) истинен → `submit` принят, `ready` |
| T8 | Порождение события успешным переходом | `revise` у `company-1`, заказ в `ready` | источник `verified` затем `checking`; запись `event` `accepted`; получатель `ready` затем `preparing` |
| T9 | Отсутствие событий при отказе источника | `cancel` у `order-unlinked`; `submit` с невыполненным условием; действие без роли | записей `event` нет, состояние не изменилось |
| T10 | Отказ доставки | получатель не запущен (`company-9`); получатель в конечном состоянии; отправитель не в связи `source`; нет обработчика; условие ложно | запись `event` с `rejected` и причиной; источник остаётся в новом состоянии; остальные получатели получают свои сообщения |
| T11 | Ошибка доставки | временная конфигурация с двумя подходящими `on_event`-переходами | запись `event` с `error`, получатель не изменён |
| T12 | Цепочка и FIFO | `cancel` у `order-3` (`order_cancelled` → `company-3` → `customer_changed` → `order-3`) | два сообщения обработаны по порядку; второе имеет `caused_by_event` первого |
| T13 | Журнал | демонстрационный блок `demo.yaml` | 41 запись `command` + 7 `event` (48 строк); каждая команда — ровно одна запись; JSON парсится Jackson; у записи команды первые поля — `command`, `user`, `object`, `state_before`, `state_after`, `result`, `reason`, затем `entry_type`, `command_id`, `emitted_events` |
| T14 | Корреляция | любая команда с событием | `event.command_id` совпадает с `command_id` команды; `event_id` входит в её `emitted_events` |
| T15 | Неизменность состояния при отказе | любые отказы | `state_before == state_after`; `last_action` не меняется |
| T16 | Загрузка конфигурации | каталог `config/` | три шаблона (`component`, `order`, `company`), по одному на класс |
| T17 | Ошибки конфигурации | временные YAML | неизвестный агрегатор, `aggregate` у предиката параметра, `action` + `on_event` одновременно, `on_event` без `source`, два шаблона на класс → `ConfigurationException` |
| T18 | Регрессия 3-1-1 | все прежние тесты | проходят; единственное ожидаемое изменение — проверка порядка полей журнала учитывает три добавленных поля **после** прежних семи |
| T19 | Оператор `!=` по состоянию связи | после §9 шага 41 (`order-2` в `cancelled`): `approve` у `company-2`, затем `revise` | `orders_not_cancelled` ложно → `revise` отклонён, `company-2` остаётся в `verified`; событий нет |

---

## 11. Трассировка требований `task_3-1-2.md`

| Пункт задания | Где реализовано |
|---|---|
| §2 «Связи объектов»: направленная именованная связь, список id, отсутствие автоматической обратной связи | `Obj.links`, `obj.targets(name)`, `objects.yaml` (`links`), §2.2, §5.1 |
| §2 «Условия»: состояние и последнее успешное действие связанного процесса | `ProcessInstance.lastActionId`, `LinkedProcessPredicate`, §5.2–§5.3 |
| §2 «Условия»: `=` и `!=` в предикате, проверка для каждого объекта связи | `LinkedProcessPredicate.eval`, §5.3 |
| §2 «Условия»: незапущенный процесс → ложь; `last_action = null` → ложь даже для `!=` | §5.3 (шаги 3–4) |
| §2 «Условия»: агрегатор `all`/`any`, обязательное поле `aggregate` | `Aggregate`, `AllAggregate`, `AnyAggregate`, `AggregateRegistry`, §5.4 |
| §2 «Условия»: пустая связь → весь предикат ложен, в том числе с `all` | §5.3 (шаг 2) |
| §2 «Условия»: `not` к итоговому результату, вхождение в ту же ДНФ | `Not`, `ConditionCompiler`, §5.3, §5.4 |
| §2 «Условия»: после изменения связанного процесса команду повторяют | сценарий §9, шаги 3–5 |
| §2 «События»: `emit` с именем события и именем связи; сообщение каждому получателю | `EmitSpec`, `EventMessage`, §5.5 |
| §2 «События»: отсутствие/пустота связи источника → исходный переход отклоняется | §5.8 (шаг 10), §5.5 (шаг 1) |
| §2 «События»: получатель не запущен → отказ при доставке, источник не откатывается | `ProcessEngine.deliver`, §5.6, §5.7 |
| §2 «События»: `on_event`, `source`, целевое состояние, необязательное условие | `EventTransition`, §5.6 |
| §2 «События»: проверка отправителя по связи **у получателя** | `EventTransition.sourceLinkId`, §5.6 (шаг 4) |
| §2 «События»: 0 переходов → отказ, >1 → ошибка, получатель не меняется | §5.6 (шаг 6–7) |
| §2 «События»: роли для событий не проверяются | §5.6 |
| §2 «События»: FIFO, после шага источника и до следующей команды, новые сообщения в конец | `Deque<EventMessage>`, §5.7 |
| §2 «События»: отказ доставки не отменяет источник и не мешает другим получателям | §5.7 |
| §2 «События»: повторной доставки нет; очередь не сохраняется | §5.7 |
| §2 «Результаты и лог»: каждая попытка обработки события, поля и причина | `EventEntry`, §6.3 |
| §2 «Результаты и лог»: запись отличается от команды и связана с породившей | `entry_type`, `command_id`, `event_id`, `caused_by_event`, §6.4 |
| §2 «Результаты и лог»: успех источника и отказ получателя — разные записи | §6.4 |
| §3 «Пример»: `order`/`company`, `customer`/`orders`, `submit`/`confirm`/`return`, `customer_changed` | §2–§4 |
| §4 «Проверки»: отказ → успех после изменения связанного; событие меняет получателя; нет событий при отказе; отказ доставки; трассировка по логу | §9, §10 (T1–T17) |
| 3-1-1: классы, наследование, роли, ДНФ, `default`/`null`, журнал | §8, §10 (T18) |

---

## 12. Границы реализации и принятые решения

1. **Составность 3-1-1 не реализуется.** Пути `состав.параметр` и `quantity_*` по-прежнему запрещены; поле `aggregate` разрешено **только** у предиката связанного процесса (`process:`). Это разные механизмы с разными правилами пустого набора.
2. **Связи не являются параметрами** и не описываются в `classes.yaml`: они задаются у готовых объектов, чтобы один шаблон работал с заказами разных заказчиков.
3. **Связи направленные и несимметричные.** Обратная связь создаётся только явной записью; состав обратной связи может быть уже прямого (`order-multi` и `order-quick` → две фирмы, у фирм — по одному заказу).
4. **`lastActionId` меняется только успешным пользовательским действием.** `start`, отказ, ошибка и обработка события его не меняют; поэтому решение нельзя «подделать» событием.
5. **Проверка `emit`-связей — до мутации, доставка — после.** Отсюда два разных класса отказов: отказ команды (нет событий) и отказ доставки (источник уже изменён).
6. **Доставка синхронная и однопоточная.** Очередь — `ArrayDeque` в памяти; внешний брокер, таймеры, повторная доставка и восстановление после перезапуска не реализуются.
7. **Предел доставки 1000 сообщений на команду** — защита от цикла конфигурации; превышение фиксируется как `error`.
8. **Событие не является командой.** Оно не имеет пользователя, не проверяет роли и не может быть подано извне.
9. **Два агрегатора реализованы**, оба используются в конфигурации (`all` — обычный порядок, `any` — ускоренный для малых сумм). Неизвестное имя агрегатора — ошибка загрузки, а не подмена алгоритма.
10. **Журнал расширен, но совместим:** семь полей 3-1-1 сохранены по именам и порядку; новые поля добавлены в конец записи команды. Записи событий имеют собственный набор полей и `entry_type: "event"`.
11. **Шаблоны обнаруживаются по маске `process*.yaml`**, по одному шаблону на файл; правило «не более одного шаблона на класс» проверяется на уровне каталога.
12. **Расширения примера** (`cancel`, `cancelled`, `order_cancelled`, обработчик `order_cancelled` у фирмы) добавлены, чтобы показать обязательные проверки: отсутствие `emit`-связи, отказ доставки незапущенному получателю, цепочку событий через FIFO. Переходы рис. 3 задания воспроизведены без изменений.
13. **Порядок диагностики** зафиксирован в §5.8 для воспроизводимости тестов; задание порядок не регламентирует.
14. **Без сторонних логгеров** (SLF4J/Logback): журнал — собственная реализация `AuditLog` на Jackson.
