package ru.etu.mopis.fsm;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import ru.etu.mopis.error.AmbiguousTransitionException;
import ru.etu.mopis.error.CommandOutcome;
import ru.etu.mopis.error.RejectedException;
import ru.etu.mopis.event.EventDelivery;
import ru.etu.mopis.event.EventMessage;
import ru.etu.mopis.expr.EvalContext;
import ru.etu.mopis.expr.ProcessLookup;
import ru.etu.mopis.expr.ProcessSnapshot;
import ru.etu.mopis.type.ClassRegistry;
import ru.etu.mopis.type.Obj;
import ru.etu.mopis.type.ObjectRepository;
import ru.etu.mopis.user.User;
import ru.etu.mopis.user.UserDirectory;

/**
 * Исполнитель процессов: общий механизм, не содержащий ни одного идентификатора
 * класса, состояния, действия, роли, связи, события или предиката конкретного варианта.
 *
 * <p>Порядок диагностики зафиксирован {@code spec.md} §5.8 для воспроизводимости.
 * Состояние процесса изменяется <b>только</b> при единственном подходящем переходе,
 * поэтому отказ по построению не меняет состояние. События создаются после фиксации
 * перехода источника и доставляются из FIFO-очереди до возврата управления.</p>
 */
public final class ProcessEngine implements ProcessLookup {

    /** Защита от зацикливания: не более стольких попыток доставки на одну команду. */
    public static final int MAX_DELIVERIES_PER_COMMAND = 1000;

    private final ClassRegistry classes;
    private final ObjectRepository objects;
    private final UserDirectory users;
    private final TemplateCatalog templates;
    private final EvalContext evalContext;
    private final Map<String, ProcessInstance> running = new LinkedHashMap<>();
    private final Deque<EventMessage> queue = new ArrayDeque<>();

    public ProcessEngine(ClassRegistry classes,
                         ObjectRepository objects,
                         UserDirectory users,
                         TemplateCatalog templates) {
        this.classes = classes;
        this.objects = objects;
        this.users = users;
        this.templates = templates;
        this.evalContext = new EvalContext(classes, objects, this);
    }

    /**
     * Запуск процесса над существующим объектом.
     * Проверки: пользователь → объект → точный шаблон класса → роль запуска → отсутствие процесса.
     */
    public ProcessInstance start(User user, String objectId) {
        if (user == null || users.find(user.id()).isEmpty()) {
            throw new RejectedException("пользователь не найден: " + (user == null ? "null" : user.id()));
        }
        Obj obj = objects.find(objectId).orElseThrow(
                () -> new RejectedException("объект не найден: " + objectId));
        StateMachine machine = templates.forClass(obj.classId()).orElseThrow(
                () -> new RejectedException("нет шаблона процесса для класса " + obj.classId()));
        if (!machine.canCreate(user)) {
            throw new RejectedException("требуется роль " + join(machine.createRoles())
                    + " для запуска процесса " + machine.processId());
        }
        if (running.containsKey(obj.id())) {
            throw new RejectedException("процесс уже запущен");
        }

        ProcessInstance instance = new ProcessInstance(
                obj.id(), obj.classId(), machine.processId(), machine.initialState().id());
        running.put(obj.id(), instance);
        return instance;
    }

    /**
     * Выполнение действия над запущенным процессом.
     * Проверки: пользователь → процесс → конечное состояние → действие → роль →
     * наличие переходов → вычисление условий → однозначность → проверка {@code emit}-связей →
     * фиксация перехода → постановка сообщений → обработка очереди.
     */
    public ActResult act(User user, String objectId, String actionId) {
        String commandId = newCommandId();
        return act(user, objectId, actionId, commandId);
    }

    /** Вариант с внешним идентификатором корреляции команды. */
    public ActResult act(User user, String objectId, String actionId, String commandId) {
        String stateBefore = stateOf(objectId);
        if (user == null || users.find(user.id()).isEmpty()) {
            throw new RejectedException("пользователь не найден: " + (user == null ? "null" : user.id()));
        }
        ProcessInstance instance = running.get(objectId);
        if (instance == null) {
            throw new RejectedException("процесс не запущен для объекта " + objectId);
        }
        Obj obj = objects.require(objectId);
        StateMachine machine = templates.requireForClass(instance.classId());
        State current = machine.state(instance.stateId());

        if (current.isFinal()) {
            throw new RejectedException("процесс завершён: из конечного состояния действия не выполняются");
        }
        if (machine.action(actionId).isEmpty()) {
            throw new RejectedException("неизвестное действие: " + actionId);
        }
        if (!current.allows(user)) {
            throw new RejectedException("требуется роль " + join(current.roles())
                    + " в состоянии " + current.id());
        }

        List<Transition> candidates = machine.transitionsFrom(current.id(), actionId);
        if (candidates.isEmpty()) {
            throw new RejectedException("нет перехода по действию " + actionId + " из состояния " + current.id());
        }

        List<Transition> matched = new ArrayList<>();
        for (Transition candidate : candidates) {
            if (candidate.isApplicable(obj, evalContext)) {
                matched.add(candidate);
            }
        }
        if (matched.isEmpty()) {
            throw new RejectedException("условие перехода не выполнено");
        }
        if (matched.size() > 1) {
            throw new AmbiguousTransitionException("неоднозначный переход: из состояния " + current.id()
                    + " по действию " + actionId + " подходит " + matched.size() + " перехода ("
                    + matched.stream().map(t -> t.sourceId() + "->" + t.targetId())
                            .collect(Collectors.joining(", ")) + ")");
        }

        Transition chosen = matched.getFirst();

        // Проверка emit-связей ДО мутации: провал → отказ без изменения состояния и событий.
        requireEmitLinks(obj, chosen.emissions());

        instance.applyUserAction(chosen.targetId(), actionId);

        // Постановка сообщений в конец очереди и последовательная обработка.
        List<String> emitted = enqueue(obj, chosen.emissions(), commandId, null);
        List<EventDelivery> deliveries = drainQueue(commandId);

        return new ActResult(stateBefore, instance.stateId(), instance.lastActionId(), emitted, deliveries);
    }

    public Optional<ProcessInstance> instanceOf(String objectId) {
        return Optional.ofNullable(running.get(objectId));
    }

    /** Текущее состояние процесса или {@code null}, если процесса нет. */
    public String stateOf(String objectId) {
        ProcessInstance instance = running.get(objectId);
        return instance == null ? null : instance.stateId();
    }

    /** Снимок процесса для интерпретатора условий (без доступа к мутациям). */
    @Override
    public Optional<ProcessSnapshot> snapshot(String objectId) {
        ProcessInstance instance = objectId == null ? null : running.get(objectId);
        if (instance == null) {
            return Optional.empty();
        }
        return Optional.of(new ProcessSnapshot(
                instance.objectId(), instance.stateId(), instance.lastActionId()));
    }

    /** Сколько сообщений ещё ожидает доставки. */
    public int pendingEvents() {
        return queue.size();
    }

    // ------------------------------------------------------------------ события

    /**
     * Проверка непустоты всех связей {@code emit.to} у объекта-источника.
     *
     * @throws RejectedException если хотя бы одна связь отсутствует или пуста
     */
    private void requireEmitLinks(Obj sourceObj, List<EmitSpec> emissions) {
        for (EmitSpec emission : emissions) {
            if (!sourceObj.hasLink(emission.linkName())) {
                throw new RejectedException("связь " + emission.linkName()
                        + " для emit " + emission.eventName() + " отсутствует или пуста");
            }
        }
    }

    /**
     * Ставит по одному сообщению на каждого получателя из связи {@code emit.to}.
     *
     * @return идентификаторы созданных сообщений в порядке постановки
     */
    private List<String> enqueue(Obj sourceObj,
                                 List<EmitSpec> emissions,
                                 String commandId,
                                 String causedByEventId) {
        List<String> ids = new ArrayList<>();
        for (EmitSpec emission : emissions) {
            for (String recipientId : sourceObj.targets(emission.linkName())) {
                EventMessage message = new EventMessage(
                        newEventId(), emission.eventName(), sourceObj.id(), recipientId,
                        commandId, causedByEventId);
                queue.addLast(message);
                ids.add(message.messageId());
            }
        }
        return ids;
    }

    /** Обрабатывает очередь до пустоты (FIFO) с защитой от зацикливания. */
    private List<EventDelivery> drainQueue(String commandId) {
        List<EventDelivery> deliveries = new ArrayList<>();
        int attempts = 0;
        while (!queue.isEmpty()) {
            if (attempts >= MAX_DELIVERIES_PER_COMMAND) {
                EventMessage dropped = queue.pollFirst();
                deliveries.add(new EventDelivery(dropped.messageId(), dropped.eventName(),
                        dropped.commandId(), dropped.causedByEventId(), dropped.sourceObjectId(),
                        dropped.recipientObjectId(), stateOf(dropped.recipientObjectId()),
                        stateOf(dropped.recipientObjectId()), CommandOutcome.ERROR,
                        "превышен предел доставки событий (возможен цикл)", List.of()));
                queue.clear();
                break;
            }
            attempts++;
            EventMessage message = queue.pollFirst();
            deliveries.add(deliver(message));
        }
        return deliveries;
    }

    /**
     * Одна попытка доставки события в соответствии с {@code spec.md} §5.6.
     * Отказ/ошибка не меняют получателя и не порождают новых сообщений.
     */
    private EventDelivery deliver(EventMessage message) {
        String recipientId = message.recipientObjectId();
        ProcessInstance recipient = running.get(recipientId);
        if (recipient == null) {
            return delivery(message, null, null, CommandOutcome.REJECTED,
                    "процесс получателя не запущен", List.of());
        }
        String stateBefore = recipient.stateId();
        StateMachine machine = templates.requireForClass(recipient.classId());
        State current = machine.state(recipient.stateId());
        if (current.isFinal()) {
            return delivery(message, stateBefore, stateBefore, CommandOutcome.REJECTED,
                    "процесс получателя завершён", List.of());
        }

        Obj recipientObj = objects.require(recipientId);

        List<EventTransition> candidates = machine.eventTransitionsFrom(
                recipient.stateId(), message.eventName());
        if (candidates.isEmpty()) {
            return delivery(message, stateBefore, stateBefore, CommandOutcome.REJECTED,
                    "нет подходящего обработчика события " + message.eventName()
                            + " в состоянии " + stateBefore, List.of());
        }

        // Проверка источника: идентификатор отправителя должен входить в связь у получателя.
        List<EventTransition> bySource = new ArrayList<>();
        for (EventTransition candidate : candidates) {
            if (candidate.allowsSender(recipientObj, message.sourceObjectId())) {
                bySource.add(candidate);
            }
        }
        if (bySource.isEmpty()) {
            String reason = recipientObj.targets(candidates.getFirst().sourceLinkId()).isEmpty()
                    ? "у получателя отсутствует связь " + candidates.getFirst().sourceLinkId()
                    : "отправитель " + message.sourceObjectId() + " не входит в связь "
                            + candidates.getFirst().sourceLinkId();
            return delivery(message, stateBefore, stateBefore, CommandOutcome.REJECTED, reason, List.of());
        }

        // Необязательное условие вычисляется относительно объекта-получателя.
        List<EventTransition> matched = new ArrayList<>();
        for (EventTransition candidate : bySource) {
            if (candidate.isApplicable(recipientObj, evalContext)) {
                matched.add(candidate);
            }
        }
        if (matched.isEmpty()) {
            return delivery(message, stateBefore, stateBefore, CommandOutcome.REJECTED,
                    "условие перехода не выполнено", List.of());
        }
        if (matched.size() > 1) {
            return delivery(message, stateBefore, stateBefore, CommandOutcome.ERROR,
                    "неоднозначный переход по событию: подходит " + matched.size() + " перехода", List.of());
        }

        EventTransition chosen = matched.getFirst();

        // Проверка emit-связей у получателя до мутации: провал → доставка отклонена.
        try {
            requireEmitLinks(recipientObj, chosen.emissions());
        } catch (RejectedException e) {
            return delivery(message, stateBefore, stateBefore, CommandOutcome.REJECTED,
                    e.reason(), List.of());
        }

        recipient.applyEvent(chosen.targetId());
        List<String> emitted = enqueue(recipientObj, chosen.emissions(),
                message.commandId(), message.messageId());
        return delivery(message, stateBefore, recipient.stateId(), CommandOutcome.ACCEPTED,
                null, emitted);
    }

    private static EventDelivery delivery(EventMessage message,
                                          String stateBefore,
                                          String stateAfter,
                                          CommandOutcome outcome,
                                          String reason,
                                          List<String> emitted) {
        return new EventDelivery(message.messageId(), message.eventName(), message.commandId(),
                message.causedByEventId(), message.sourceObjectId(), message.recipientObjectId(),
                stateBefore, stateAfter, outcome, reason, emitted);
    }

    private static String newCommandId() {
        return "cmd-" + UUID.randomUUID().toString().replace("-", "");
    }

    private static String newEventId() {
        return "evt-" + UUID.randomUUID().toString().replace("-", "");
    }

    public ClassRegistry classes() {
        return classes;
    }

    public ObjectRepository objects() {
        return objects;
    }

    public UserDirectory users() {
        return users;
    }

    public TemplateCatalog templates() {
        return templates;
    }

    public EvalContext evalContext() {
        return evalContext;
    }

    private static String join(Iterable<String> values) {
        List<String> list = new ArrayList<>();
        values.forEach(list::add);
        return String.join(", ", list);
    }
}
