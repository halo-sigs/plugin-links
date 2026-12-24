package run.halo.links;

import java.util.Set;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import run.halo.app.extension.ExtensionClient;
import run.halo.app.extension.ExtensionUtil;
import run.halo.app.extension.controller.Controller;
import run.halo.app.extension.controller.ControllerBuilder;
import run.halo.app.extension.controller.Reconciler;
import run.halo.links.extension.Link;
import run.halo.links.extension.LinkGroup;
import run.halo.links.rss.LinkFeedItemStore;
import run.halo.links.rss.LinkFeedOperationCoordinator;

@Component
public class LinkReconciler implements Reconciler<Reconciler.Request> {

    static final String FINALIZER = "link.halo.run/rss-cache-cleanup";

    private final ExtensionClient client;

    private final LinkFeedItemStore itemStore;

    private final LinkFeedOperationCoordinator operationCoordinator;

    @Autowired
    public LinkReconciler(ExtensionClient client, LinkFeedItemStore itemStore,
        LinkFeedOperationCoordinator operationCoordinator) {
        this.client = client;
        this.itemStore = itemStore;
        this.operationCoordinator = operationCoordinator;
    }

    LinkReconciler(ExtensionClient client, LinkFeedItemStore itemStore) {
        this(client, itemStore, new LinkFeedOperationCoordinator());
    }

    @Override
    public Result reconcile(Request request) {
        return operationCoordinator.coordinateBlocking(request.name(),
            () -> reconcileLocked(request));
    }

    private Result reconcileLocked(Request request) {
        client.fetch(Link.class, request.name()).ifPresent(link -> {
            var metadata = link.getMetadata();
            if (metadata == null) {
                return;
            }
            if (ExtensionUtil.isDeleted(link)) {
                itemStore.deleteByLinkName(request.name());
                itemStore.deleteLinkVisibility(request.name());
                if (ExtensionUtil.removeFinalizers(metadata, Set.of(FINALIZER))) {
                    client.update(link);
                }
                return;
            }
            itemStore.upsertLinkVisibility(request.name(), isPrivate(link));
            if (ExtensionUtil.addFinalizers(metadata, Set.of(FINALIZER))) {
                client.update(link);
                return;
            }
            if (!isRssEnabled(link)) {
                itemStore.deleteByLinkName(request.name());
                if (link.getStatus().getRss() != null) {
                    link.getStatus().setRss(null);
                    client.update(link);
                }
            }
        });
        return Result.doNotRetry();
    }

    private boolean isPrivate(Link link) {
        var spec = link.getSpec();
        if (spec == null) {
            return false;
        }
        if (Boolean.TRUE.equals(spec.getPrivateLink())) {
            return true;
        }
        if (StringUtils.isBlank(spec.getGroupName())) {
            return false;
        }
        return client.fetch(LinkGroup.class, spec.getGroupName())
            .filter(group -> !ExtensionUtil.isDeleted(group))
            .map(group -> group.getSpec() != null
                && Boolean.TRUE.equals(group.getSpec().getPrivateGroup()))
            .orElse(false);
    }

    private static boolean isRssEnabled(Link link) {
        return link.getSpec() != null
            && link.getSpec().getRss() != null
            && Boolean.TRUE.equals(link.getSpec().getRss().getEnabled());
    }

    @Override
    public Controller setupWith(ControllerBuilder builder) {
        return builder
            .extension(new Link())
            .syncAllOnStart(true)
            .build();
    }
}
