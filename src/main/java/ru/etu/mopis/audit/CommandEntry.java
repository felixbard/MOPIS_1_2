package ru.etu.mopis.audit;

import java.util.List;

import ru.etu.mopis.error.CommandOutcome;

/**
 * Запись обработанной пользовательской команды.
 *
 * <p>Семь полей 3-1-1 ({@code command}, {@code user}, {@code object}, {@code state_before},
 * {@code state_after}, {@code result}, {@code reason}) сохранены по именам и порядку;
 * {@code entry_type}, {@code command_id} и {@code emitted_events} добавлены в конец записи.</p>
 *
 * @param commandType     тип команды: {@code start} или {@code action}
 * @param userId          пользователь из команды
 * @param objectId        объект из команды
 * @param actionId        действие (только для {@code action}), иначе {@code null}
 * @param stateBefore     состояние до обработки или {@code null}
 * @param stateAfter      состояние после обработки
 * @param result          исход обработки
 * @param reason          причина отказа/ошибки, {@code null} при успехе
 * @param commandId       идентификатор корреляции команды ({@code cmd-...})
 * @param emittedEventIds id сообщений, непосредственно созданных переходом команды
 */
public record CommandEntry(String commandType,
                           String userId,
                           String objectId,
                           String actionId,
                           String stateBefore,
                           String stateAfter,
                           CommandOutcome result,
                           String reason,
                           String commandId,
                           List<String> emittedEventIds) implements AuditEntry {

    public CommandEntry {
        emittedEventIds = emittedEventIds == null ? List.of() : List.copyOf(emittedEventIds);
    }

    /** Конструктор 3-1-1: идентификаторы корреляции генерируются. */
    public CommandEntry(String commandType,
                        String userId,
                        String objectId,
                        String actionId,
                        String stateBefore,
                        String stateAfter,
                        CommandOutcome result,
                        String reason) {
        this(commandType, userId, objectId, actionId, stateBefore, stateAfter, result, reason,
                "cmd-" + java.util.UUID.randomUUID().toString().replace("-", ""), List.of());
    }

    @Override
    public EntryType entryType() {
        return EntryType.COMMAND;
    }
}
