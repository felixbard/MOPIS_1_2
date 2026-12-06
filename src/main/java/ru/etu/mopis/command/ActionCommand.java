package ru.etu.mopis.command;

import ru.etu.mopis.error.CommandOutcome;
import ru.etu.mopis.error.RejectedException;
import ru.etu.mopis.fsm.ActResult;
import ru.etu.mopis.fsm.ProcessEngine;
import ru.etu.mopis.user.User;

/**
 * Команда выполнения действия над запущенным процессом.
 * Переносит поля {@link ActResult} в {@link CommandResult}, дополняя исходом и сообщением.
 */
public final class ActionCommand implements Command {

    private final ProcessEngine engine;
    private final String userId;
    private final String objectId;
    private final String actionId;
    private final String commandId;

    public ActionCommand(ProcessEngine engine, String userId, String objectId, String actionId) {
        this(engine, userId, objectId, actionId, null);
    }

    public ActionCommand(ProcessEngine engine, String userId, String objectId,
                         String actionId, String commandId) {
        this.engine = engine;
        this.userId = userId;
        this.objectId = objectId;
        this.actionId = actionId;
        this.commandId = commandId;
    }

    public String userId() {
        return userId;
    }

    public String objectId() {
        return objectId;
    }

    public String actionId() {
        return actionId;
    }

    @Override
    public CommandResult execute() {
        String stateBefore = engine.stateOf(objectId);
        User user = engine.users().find(userId).orElseThrow(
                () -> new RejectedException("пользователь не найден: " + userId));
        ActResult result = commandId == null
                ? engine.act(user, objectId, actionId)
                : engine.act(user, objectId, actionId, commandId);
        return new CommandResult(CommandOutcome.ACCEPTED, stateBefore, result.stateAfter(), null,
                "переход выполнен", result.emittedEventIds(), result.deliveries());
    }
}
