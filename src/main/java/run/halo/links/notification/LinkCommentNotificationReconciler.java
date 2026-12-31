package run.halo.links.notification;

import java.time.Duration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import run.halo.app.core.extension.content.Comment;
import run.halo.app.extension.ExtensionClient;
import run.halo.app.extension.controller.Controller;
import run.halo.app.extension.controller.ControllerBuilder;
import run.halo.app.extension.controller.Reconciler;

/**
 * Add-event-only controller that notifies configured users about new link-page comments.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LinkCommentNotificationReconciler
    implements Reconciler<Reconciler.Request> {

    private static final Duration PROCESSING_TIMEOUT = Duration.ofSeconds(20);

    private final ExtensionClient client;

    private final LinkCommentNotificationPublisher publisher;

    @Override
    public Result reconcile(Request request) {
        try {
            client.fetch(Comment.class, request.name()).ifPresent(comment ->
                publisher.publish(comment).block(PROCESSING_TIMEOUT));
        } catch (RuntimeException error) {
            log.warn("[plugin-links] Failed to publish notification for comment [{}]",
                request.name(), error);
        }
        return Result.doNotRetry();
    }

    @Override
    public Controller setupWith(ControllerBuilder builder) {
        return builder
            .extension(new Comment())
            .syncAllOnStart(false)
            .workerCount(1)
            .onUpdateMatcher(extension -> false)
            .onDeleteMatcher(extension -> false)
            .build();
    }
}
