package run.halo.links;

import static run.halo.app.extension.index.query.Queries.equal;
import static run.halo.app.extension.index.query.Queries.isNull;

import java.util.LinkedHashMap;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import run.halo.app.extension.ExtensionClient;
import run.halo.app.extension.ExtensionUtil;
import run.halo.app.extension.ListOptions;
import run.halo.app.extension.controller.Controller;
import run.halo.app.extension.controller.ControllerBuilder;
import run.halo.app.extension.controller.Reconciler;
import run.halo.links.extension.Link;
import run.halo.links.extension.LinkGroup;
import run.halo.links.rss.LinkFeedVisibilityStore;

/**
 * Keeps the effective privacy of links in a group in sync with that group.
 */
@Component
public class LinkGroupReconciler implements Reconciler<Reconciler.Request> {

    private final ExtensionClient client;

    private final LinkFeedVisibilityStore visibilityStore;

    public LinkGroupReconciler(ExtensionClient client,
        LinkFeedVisibilityStore visibilityStore) {
        this.client = client;
        this.visibilityStore = visibilityStore;
    }

    @Override
    public Result reconcile(Request request) {
        boolean groupPrivate = client.fetch(LinkGroup.class, request.name())
            .filter(group -> !ExtensionUtil.isDeleted(group))
            .map(group -> group.getSpec() != null
                && Boolean.TRUE.equals(group.getSpec().getPrivateGroup()))
            .orElse(false);
        var options = ListOptions.builder()
            .andQuery(isNull("metadata.deletionTimestamp"))
            .andQuery(equal("spec.groupName", request.name()))
            .build();
        Map<String, Boolean> visibilities = new LinkedHashMap<>();
        for (Link link : client.listAll(Link.class, options, Sort.unsorted())) {
            var metadata = link.getMetadata();
            var spec = link.getSpec();
            if (metadata == null || StringUtils.isBlank(metadata.getName()) || spec == null) {
                continue;
            }
            visibilities.put(metadata.getName(),
                groupPrivate || Boolean.TRUE.equals(spec.getPrivateLink()));
        }
        if (!visibilities.isEmpty()) {
            visibilityStore.upsertLinkVisibilities(visibilities);
        }
        return Result.doNotRetry();
    }

    @Override
    public Controller setupWith(ControllerBuilder builder) {
        return builder
            .extension(new LinkGroup())
            .syncAllOnStart(false)
            .build();
    }
}
