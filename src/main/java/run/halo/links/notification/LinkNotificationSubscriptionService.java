package run.halo.links.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

@Component
@RequiredArgsConstructor
public class LinkNotificationSubscriptionService {

    private final LinkApplicationNotificationSubscriptionManager applicationManager;

    private final LinkCommentNotificationSubscriptionManager commentManager;

    public Mono<Void> reconcileAll() {
        return Mono.whenDelayError(
            applicationManager.reconcile().then(),
            commentManager.reconcile().then()
        );
    }

    public Mono<Void> cleanupAll() {
        return Mono.whenDelayError(
            applicationManager.cleanup(),
            commentManager.cleanup()
        );
    }
}
