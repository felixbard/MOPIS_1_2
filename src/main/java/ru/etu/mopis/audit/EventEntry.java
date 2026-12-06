package ru.etu.mopis.audit;

import java.util.List;

import ru.etu.mopis.error.CommandOutcome;

/**
 * Запись одной попытки доставки события (успех, отказ или ошибка).
 *
 * @param eventName       имя события
 * @param eventId         идентификатор сообщения ({@code evt-...})
 * @param commandId       команда, породившая цепочку (идентификатор корреляции)
 * @param causedByEventId id родительского события или {@code null}, если порождено командой
 * @param sourceObjectId  объект-источник
 * @param recipientObjectId объект-получатель
 * @param stateBefore     состояние процесса получателя до доставки или {@code null}
 * @param stateAfter      состояние процесса получателя после доставки
 * @param result          исход доставки
 * @param reason          причина отказа/ошибки, {@code null} при успехе
 * @param emittedEventIds id сообщений, созданных этим переходом-обработчиком
 */
public record EventEntry(String eventName,
                         String eventId,
                         String commandId,
                         String causedByEventId,
                         String sourceObjectId,
                         String recipientObjectId,
                         String stateBefore,
                         String stateAfter,
                         CommandOutcome result,
                         String reason,
                         List<String> emittedEventIds) implements AuditEntry {

    public EventEntry {
        emittedEventIds = emittedEventIds == null ? List.of() : List.copyOf(emittedEventIds);
    }

    @Override
    public EntryType entryType() {
        return EntryType.EVENT;
    }

    @Override
    public String objectId() {
        return recipientObjectId;
    }
}
