package run.halo.links;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import run.halo.app.extension.ListOptions;
import run.halo.app.extension.ListResult;
import run.halo.app.extension.Metadata;
import run.halo.app.extension.PageRequestImpl;
import run.halo.app.extension.ReactivePresentationExtensionClient;
import run.halo.links.extension.Link;
import run.halo.links.extension.LinkGroup;
import run.halo.links.finders.impl.LinkFeedFinderImpl;
import run.halo.links.rss.LinkFeedItem;
import run.halo.links.rss.LinkFeedItemQuery;
import run.halo.links.rss.LinkFeedItemStore;
import run.halo.links.rss.LinkFeedPublicSettingsFetcher;
import run.halo.links.service.LinkFeedPublicQueryService;
import run.halo.links.service.LinkPrivateAccessChecker;
import run.halo.links.service.LinkPublicQueryService;
import run.halo.links.service.impl.LinkFeedPublicQueryServiceImpl;
import run.halo.links.service.impl.LinkPublicQueryServiceImpl;
import run.halo.links.support.QueryConditionEvaluator;
import run.halo.links.vo.LinkGroupVo;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

class LinkLocalizationSupportTest {

    @Test
    void publicQueryServiceUsesPresentationClientForLinksGroupsAndRandom() {
        var presentationClient = mock(ReactivePresentationExtensionClient.class);
        var accessChecker = mock(LinkPrivateAccessChecker.class);
        var localizedLink = link("link-halo", "Halo Site", "https://halo.run/en",
            "https://halo.run/logo-en.png", "Open source CMS", "friends");
        var localizedGroup = group("friends", "Friends", 0);

        when(accessChecker.canViewPrivateLinks()).thenReturn(Mono.just(false));
        when(presentationClient.listBy(eq(Link.class), any(ListOptions.class), any()))
            .thenReturn(Mono.just(new ListResult<>(1, 10, 1L, List.of(localizedLink))));
        when(presentationClient.listAll(eq(Link.class), any(ListOptions.class), any(Sort.class)))
            .thenReturn(Flux.just(localizedLink));
        when(presentationClient.listAll(eq(LinkGroup.class), any(ListOptions.class),
            any(Sort.class)))
            .thenAnswer(invocation -> {
                ListOptions options = invocation.getArgument(1);
                return QueryConditionEvaluator.matches(options, localizedGroup)
                    ? Flux.just(localizedGroup)
                    : Flux.empty();
            });
        when(presentationClient.countBy(eq(Link.class), any(ListOptions.class)))
            .thenReturn(Mono.just(1L));

        var service = new LinkPublicQueryServiceImpl(presentationClient, accessChecker);

        var page = service.listLinks(new ListOptions(), PageRequestImpl.of(1, 10)).block();
        assertThat(page).isNotNull();
        assertThat(page.getItems()).singleElement().satisfies(vo -> {
            assertThat(vo.getSpec().getDisplayName()).isEqualTo("Halo Site");
            assertThat(vo.getSpec().getDescription()).isEqualTo("Open source CMS");
            assertThat(vo.getSpec().getLogo()).isEqualTo("https://halo.run/logo-en.png");
            assertThat(vo.getSpec().getUrl()).isEqualTo("https://halo.run/en");
        });

        var allLinks = service.listAll(new ListOptions(), Sort.unsorted()).block();
        assertThat(allLinks).singleElement()
            .extracting(vo -> vo.getSpec().getDisplayName())
            .isEqualTo("Halo Site");

        var groups = service.listAllGroups(new ListOptions()).block();
        assertThat(groups).singleElement()
            .extracting(vo -> vo.getSpec().getDisplayName())
            .isEqualTo("Friends");

        var randomLinks = service.random(1).block();
        assertThat(randomLinks).singleElement()
            .extracting(vo -> vo.getSpec().getDisplayName())
            .isEqualTo("Halo Site");
    }

    @Test
    void feedPublicQueryServiceUsesPresentationClientForLinkMetadata() {
        var presentationClient = mock(ReactivePresentationExtensionClient.class);
        var itemStore = mock(LinkFeedItemStore.class);
        var settingsFetcher = mock(LinkFeedPublicSettingsFetcher.class);
        var linkPublicQueryService = mock(LinkPublicQueryService.class);

        var localizedGroup = group("friends", "Friends", 0);
        var localizedLink = link("link-halo", "Halo Blog", "https://halo.run/en",
            "https://halo.run/logo-en.png", "Blog description", "friends");
        var feedItem = feedItem("item-1", "link-halo", "Release Notes");

        when(linkPublicQueryService.canViewPrivateLinks()).thenReturn(Mono.just(false));
        when(linkPublicQueryService.listAllGroups(any(ListOptions.class)))
            .thenReturn(Mono.just(List.of(LinkGroupVo.from(localizedGroup))));
        when(linkPublicQueryService.visibleLinkOptions(any(ListOptions.class)))
            .thenReturn(Mono.just(ListOptions.builder().build()));
        when(itemStore.listRecent(any(LinkFeedItemQuery.class))).thenReturn(List.of(feedItem));
        when(presentationClient.listAll(eq(Link.class), any(ListOptions.class), any(Sort.class)))
            .thenReturn(Flux.just(localizedLink));

        var service = new LinkFeedPublicQueryServiceImpl(
            presentationClient, itemStore, settingsFetcher, linkPublicQueryService);

        var page = service.listFeeds(null, new LinkFeedItemQuery()).block();
        assertThat(page).isNotNull();
        assertThat(page.getItems()).singleElement().satisfies(vo -> {
            assertThat(vo.getAuthor()).isEqualTo("Halo Blog");
            assertThat(vo.getAuthorLogo()).isEqualTo("https://halo.run/logo-en.png");
            assertThat(vo.getAuthorUrl()).isEqualTo("https://halo.run/en");
        });

        var groupPage = service.listFeeds("friends", new LinkFeedItemQuery()).block();
        assertThat(groupPage).isNotNull();
        assertThat(groupPage.getItems()).singleElement().satisfies(vo -> {
            assertThat(vo.getAuthor()).isEqualTo("Halo Blog");
            assertThat(vo.getAuthorLogo()).isEqualTo("https://halo.run/logo-en.png");
            assertThat(vo.getAuthorUrl()).isEqualTo("https://halo.run/en");
        });
    }

    @Test
    void feedFinderUsesPresentationClientForGroupedLinkFeeds() {
        var presentationClient = mock(ReactivePresentationExtensionClient.class);
        var feedPublicQueryService = mock(LinkFeedPublicQueryService.class);
        var itemStore = mock(LinkFeedItemStore.class);
        var linkPublicQueryService = mock(LinkPublicQueryService.class);

        var localizedGroup = group("friends", "Friends", 0);
        var localizedLink = link("link-halo", "Halo Blog", "https://halo.run/en",
            "https://halo.run/logo-en.png", "Blog description", "friends");
        var feedItem = feedItem("item-1", "link-halo", "Release Notes");

        when(feedPublicQueryService.isPublicEnabled()).thenReturn(Mono.just(true));
        when(linkPublicQueryService.visibleGroupOptions(any(ListOptions.class)))
            .thenReturn(Mono.just(ListOptions.builder().build()));
        when(linkPublicQueryService.visibleLinkOptions(any(ListOptions.class)))
            .thenReturn(Mono.just(ListOptions.builder().build()));
        when(presentationClient.listAll(eq(LinkGroup.class), any(ListOptions.class),
            any(Sort.class)))
            .thenReturn(Flux.just(localizedGroup));
        when(presentationClient.listAll(eq(Link.class), any(ListOptions.class), any(Sort.class)))
            .thenReturn(Flux.just(localizedLink));
        when(itemStore.listRecent(any(LinkFeedItemQuery.class))).thenReturn(List.of(feedItem));

        var finder = new LinkFeedFinderImpl(
            presentationClient, feedPublicQueryService, itemStore, linkPublicQueryService);

        var groups = finder.groupBy(5).collectList().block();
        assertThat(groups).singleElement().satisfies(groupVo -> {
            assertThat(groupVo.getSpec().getDisplayName()).isEqualTo("Friends");
            assertThat(groupVo.getLinks()).singleElement().satisfies(linkFeedVo -> {
                assertThat(linkFeedVo.getSpec().getDisplayName()).isEqualTo("Halo Blog");
                assertThat(linkFeedVo.getSpec().getDescription()).isEqualTo("Blog description");
                assertThat(linkFeedVo.getSpec().getLogo())
                    .isEqualTo("https://halo.run/logo-en.png");
                assertThat(linkFeedVo.getSpec().getUrl()).isEqualTo("https://halo.run/en");
                assertThat(linkFeedVo.getFeeds()).singleElement().satisfies(itemVo -> {
                    assertThat(itemVo.getAuthor()).isEqualTo("Halo Blog");
                    assertThat(itemVo.getAuthorLogo()).isEqualTo("https://halo.run/logo-en.png");
                    assertThat(itemVo.getAuthorUrl()).isEqualTo("https://halo.run/en");
                });
            });
        });
    }

    @Test
    void roundTripsLinkAndLinkGroupThroughJacksonForTranslationProjection() {
        var now = Instant.parse("2026-12-25T08:00:00Z");
        var sourceLink = link("link-roundtrip", "源站名称", "https://example.com",
            "https://example.com/logo.png", "中文描述", "friends");
        sourceLink.getSpec().setPrivateLink(true);
        var rssSpec = new Link.RssSpec();
        rssSpec.setEnabled(true);
        rssSpec.setFeedUrls(List.of("https://example.com/rss.xml"));
        sourceLink.getSpec().setRss(rssSpec);

        var verificationSpec = new Link.VerificationSpec();
        verificationSpec.setBacklinkScanUrl("https://example.com/links");
        sourceLink.getSpec().setVerification(verificationSpec);

        var feedStatus = new Link.RssFeedStatus();
        feedStatus.setUrl("https://example.com/rss.xml");
        feedStatus.setLastFetchedAt(now);
        feedStatus.setLastSuccessAt(now);
        feedStatus.setFailureCount(0);
        feedStatus.setLatestPublishedAt(now);
        feedStatus.setItemCount(3L);

        var rssStatus = new Link.RssStatus();
        rssStatus.setLastFetchedAt(now);
        rssStatus.setLastSuccessAt(now);
        rssStatus.setFailureCount(0);
        rssStatus.setLatestPublishedAt(now);
        rssStatus.setItemCount(3L);
        rssStatus.setFeeds(List.of(feedStatus));

        var accessStatus = new Link.AccessStatus();
        accessStatus.setState(Link.AccessState.ACCESSIBLE);
        accessStatus.setCheckedAt(now);
        accessStatus.setStatusCode(200);
        accessStatus.setFinalUrl("https://example.com/");

        var backlinkStatus = new Link.BacklinkStatus();
        backlinkStatus.setState(Link.BacklinkState.FOUND);
        backlinkStatus.setCheckedAt(now);
        backlinkStatus.setScanUrl("https://example.com/links");
        backlinkStatus.setTargetUrl("https://my.halo.run");
        backlinkStatus.setMatchedUrl("https://my.halo.run");

        var verificationStatus = new Link.VerificationStatus();
        verificationStatus.setLastCheckedAt(now);
        verificationStatus.setAccess(accessStatus);
        verificationStatus.setBacklink(backlinkStatus);

        sourceLink.getStatus().setRss(rssStatus);
        sourceLink.getStatus().setVerification(verificationStatus);

        var mapper = JsonMapper.builder().build();
        ObjectNode linkTree = mapper.valueToTree(sourceLink);
        ObjectNode linkSpecNode = (ObjectNode) linkTree.path("spec");
        linkSpecNode.put("displayName", "Localized Site");
        linkSpecNode.put("description", "English description");
        linkSpecNode.put("logo", "https://example.com/logo-en.png");
        linkSpecNode.put("url", "https://example.com/en");

        var projectedLink = mapper.convertValue(linkTree, Link.class);
        assertThat(projectedLink.getMetadata().getName()).isEqualTo("link-roundtrip");
        assertThat(projectedLink.getSpec().getDisplayName()).isEqualTo("Localized Site");
        assertThat(projectedLink.getSpec().getDescription()).isEqualTo("English description");
        assertThat(projectedLink.getSpec().getLogo()).isEqualTo("https://example.com/logo-en.png");
        assertThat(projectedLink.getSpec().getUrl()).isEqualTo("https://example.com/en");
        assertThat(projectedLink.getSpec().getGroupName()).isEqualTo("friends");
        assertThat(projectedLink.getSpec().getPrivateLink()).isTrue();
        assertThat(projectedLink.getSpec().getRss().getFeedUrls())
            .containsExactly("https://example.com/rss.xml");
        assertThat(projectedLink.getStatus().getVerification().getAccess().getState())
            .isEqualTo(Link.AccessState.ACCESSIBLE);
        assertThat(projectedLink.getStatus().getRss().getLastSuccessAt()).isEqualTo(now);

        var sourceGroup = group("friends", "朋友们", 1);
        sourceGroup.getSpec().setPrivateGroup(true);
        sourceGroup.getSpec().setLinks(new LinkedHashSet<>(List.of("link-roundtrip")));
        ObjectNode groupTree = mapper.valueToTree(sourceGroup);
        ((ObjectNode) groupTree.path("spec")).put("displayName", "Friends");

        var projectedGroup = mapper.convertValue(groupTree, LinkGroup.class);
        assertThat(projectedGroup.getMetadata().getName()).isEqualTo("friends");
        assertThat(projectedGroup.getSpec().getDisplayName()).isEqualTo("Friends");
        assertThat(projectedGroup.getSpec().getPriority()).isEqualTo(1);
        assertThat(projectedGroup.getSpec().getPrivateGroup()).isTrue();
        assertThat(projectedGroup.getSpec().getLinks()).containsExactly("link-roundtrip");
    }

    private static Link link(String name, String displayName, String url, String logo,
        String description, String groupName) {
        var link = new Link();
        var metadata = new Metadata();
        metadata.setName(name);
        metadata.setCreationTimestamp(Instant.parse("2026-12-25T00:00:00Z"));
        link.setMetadata(metadata);

        var spec = new Link.LinkSpec();
        spec.setDisplayName(displayName);
        spec.setUrl(url);
        spec.setLogo(logo);
        spec.setDescription(description);
        spec.setGroupName(groupName);
        spec.setPriority(0);
        link.setSpec(spec);
        return link;
    }

    private static LinkGroup group(String name, String displayName, int priority) {
        var group = new LinkGroup();
        var metadata = new Metadata();
        metadata.setName(name);
        metadata.setCreationTimestamp(Instant.parse("2026-12-25T00:00:00Z"));
        group.setMetadata(metadata);

        var spec = new LinkGroup.LinkGroupSpec();
        spec.setDisplayName(displayName);
        spec.setPriority(priority);
        group.setSpec(spec);
        return group;
    }

    private static LinkFeedItem feedItem(String id, String linkName, String title) {
        var item = new LinkFeedItem();
        item.setId(id);
        item.setLinkName(linkName);
        item.setTitle(title);
        item.setUrl("https://halo.run/posts/1");
        item.setPublishedAt(Instant.parse("2026-12-25T06:00:00Z"));
        item.setFetchedAt(Instant.parse("2026-12-25T07:00:00Z"));
        return item;
    }
}
