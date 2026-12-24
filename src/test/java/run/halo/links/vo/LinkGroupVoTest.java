package run.halo.links.vo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import run.halo.app.extension.Metadata;
import run.halo.links.extension.LinkGroup;

class LinkGroupVoTest {

    @Test
    void shouldHideDeprecatedLinkNamesFromPublicGroupVos() {
        LinkGroup group = groupWithLegacyLinks();

        LinkGroupVo groupVo = LinkGroupVo.from(group);

        assertThat(groupVo.getSpec().getDisplayName()).isEqualTo("Friends");
        assertThat(groupVo.getSpec().getPriority()).isEqualTo(2);
        assertThat(groupVo.getSpec().getPrivateGroup()).isTrue();
        assertThat(groupVo.getSpec().getLinks()).isNull();

        LinkFeedGroupVo feedGroupVo = LinkFeedGroupVo.from(group);

        assertThat(feedGroupVo.getSpec().getDisplayName()).isEqualTo("Friends");
        assertThat(feedGroupVo.getSpec().getPriority()).isEqualTo(2);
        assertThat(feedGroupVo.getSpec().getPrivateGroup()).isTrue();
        assertThat(feedGroupVo.getSpec().getLinks()).isNull();

        assertThat(group.getSpec().getLinks())
            .containsExactly("public-link", "private-link");
    }

    @Test
    void shouldPreserveNullSpec() {
        LinkGroup group = new LinkGroup();
        Metadata metadata = new Metadata();
        metadata.setName("empty-group");
        group.setMetadata(metadata);

        assertThat(LinkGroupVo.from(group).getSpec()).isNull();
        assertThat(LinkFeedGroupVo.from(group).getSpec()).isNull();
    }

    private static LinkGroup groupWithLegacyLinks() {
        LinkGroup group = new LinkGroup();
        Metadata metadata = new Metadata();
        metadata.setName("friends");
        group.setMetadata(metadata);
        LinkGroup.LinkGroupSpec spec = new LinkGroup.LinkGroupSpec();
        spec.setDisplayName("Friends");
        spec.setPriority(2);
        spec.setPrivateGroup(true);
        spec.setLinks(new LinkedHashSet<>(List.of("public-link", "private-link")));
        group.setSpec(spec);
        return group;
    }
}
