package ru.etu.mopis.event;

import java.util.List;

import ru.etu.mopis.error.CommandOutcome;

/**
 * Результат одной попытки доставки события (используется и для журнала, и для вывода).
 *
 * @param eventId          идентификатор сообщения
 * @param eventName        имя события
 * @param commandId        команда, породившая цепочку
 * @param causedByEventId  родительское событие или {@code null}
 * @param sourceObjectId   объект-источник
 * @param recipientObjectId объект-получатель
 * @param stateBefore      состояние процесса получателя до доставки или {@code null}
 * @param stateAfter       состояние процесса получателя после доставки
 * @param outcome          исход доставки
 * @param reason           причина отказа/ошибки, {@code null} при успехе
 * @param emittedEventIds  id сообщений, созданных этим переходом-обработчиком
 */
public record EventDelivery(String eventId,
                            String eventName,
                            String commandId,
                            String causedByEventId,
                            String sourceObjectId,
                            String recipientObjectId,
                            String stateBefore,
                            String stateAfter,
                            CommandOutcome outcome,
                            String reason,
                            List<String> emittedEventIds) {

    public EventDelivery {
        emittedEventIds = emittedEventIds == null ? List.of() : List.copyOf(emittedEventIds);
    }
}
