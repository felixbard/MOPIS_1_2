package ru.etu.mopis.command;

import java.util.List;

import ru.etu.mopis.error.CommandOutcome;
import ru.etu.mopis.event.EventDelivery;

/**
 * Результат команды для вызывающей стороны.
 *
 * <p>Конструктор из пяти аргументов сохранён ради совместимости 3-1-1; он создаёт пустые
 * списки событий и доставок.</p>
 *
 * @param outcome         исход обработки команды
 * @param stateBefore     состояние до обработки ({@code null}, если процесса не было)
 * @param stateAfter      состояние после обработки
 * @param reason          причина отказа/ошибки ({@code null} при успехе)
 * @param message         краткое человекочитаемое сообщение
 * @param emittedEventIds id сообщений, созданных переходом команды
 * @param deliveries      все попытки доставки, порождённые командой, в порядке FIFO
 */
public record CommandResult(CommandOutcome outcome,
                            String stateBefore,
                            String stateAfter,
                            String reason,
                            String message,
                            List<String> emittedEventIds,
                            List<EventDelivery> deliveries) {

    public CommandResult {
        emittedEventIds = emittedEventIds == null ? List.of() : List.copyOf(emittedEventIds);
        deliveries = deliveries == null ? List.of() : List.copyOf(deliveries);
    }

    public CommandResult(CommandOutcome outcome,
                         String stateBefore,
                         String stateAfter,
                         String reason,
                         String message) {
        this(outcome, stateBefore, stateAfter, reason, message, List.of(), List.of());
    }

    public boolean accepted() {
        return outcome == CommandOutcome.ACCEPTED;
    }
}
