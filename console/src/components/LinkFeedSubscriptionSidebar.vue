<script lang="ts" setup>
import type { Link, LinkFeedUnreadSummary } from "@/api/generated";
import { linkTitle, rssFeedUrls } from "@/composables/link-feed-status";
import { linkFeedUnreadCount } from "@/composables/use-link-feed-unread-summary";
import { VCard, VEmpty, VLoading, VScrollArea, VTag } from "@halo-dev/components";
import { useMediaQuery } from "@vueuse/core";
import { computed } from "vue";
import Rss2FillIcon from "~icons/mingcute/rss-2-fill";

const props = defineProps<{
  links: Link[];
  selectedLinkName: string;
  unreadSummary?: LinkFeedUnreadSummary;
  loading?: boolean;
}>();

const emit = defineEmits<{
  (event: "selectLink", name: string): void;
}>();

const totalUnreadCount = computed(() => {
  return props.unreadSummary?.totalUnreadCount || 0;
});

const isDesktop = useMediaQuery("(min-width: 1024px)");
const scrollOrientation = computed<"vertical" | "horizontal">(() => (isDesktop.value ? "vertical" : "horizontal"));

function unreadCount(link: Link) {
  return linkFeedUnreadCount(props.unreadSummary, link.metadata.name);
}

function linkSubtitle(link: Link) {
  const feedUrls = rssFeedUrls(link);
  if (feedUrls.length > 1) {
    return `${feedUrls.length} 个订阅源`;
  }
  return link.spec?.url || feedUrls[0];
}

function itemCountText(count?: number) {
  if (count === undefined) {
    return "";
  }
  return count > 999 ? "999+" : `${count}`;
}
</script>

<template>
  <VCard as="aside" title="订阅" class=":uno: subscription-panel">
    <template #actions>
      <VTag color="neutral" variant="soft" size="sm">{{ links.length }}</VTag>
    </template>

    <VLoading v-if="loading && !links.length" />

    <VScrollArea v-else :key="scrollOrientation" :orientation="scrollOrientation" class=":uno: subscription-scroll">
      <div class=":uno: subscription-list">
        <button
          type="button"
          class=":uno: subscription-item"
          :class="{
            ':uno: subscription-item--active': !selectedLinkName,
          }"
          :aria-pressed="!selectedLinkName"
          @click="emit('selectLink', '')"
        >
          <span class=":uno: subscription-avatar subscription-avatar--all">
            <Rss2FillIcon class=":uno: subscription-avatar__icon" />
          </span>
          <span class=":uno: subscription-item__content">
            <span class=":uno: subscription-item__title">全部动态</span>
            <span class=":uno: subscription-item__subtitle">所有订阅源</span>
          </span>
          <span
            class=":uno: subscription-item__count"
            :class="{ ':uno: subscription-item__count--muted': !totalUnreadCount }"
          >
            {{ itemCountText(totalUnreadCount) }}
          </span>
        </button>

        <button
          v-for="link in links"
          :key="link.metadata.name"
          type="button"
          class=":uno: subscription-item"
          :class="{
            ':uno: subscription-item--active': selectedLinkName === link.metadata.name,
          }"
          :aria-pressed="selectedLinkName === link.metadata.name"
          @click="emit('selectLink', link.metadata.name)"
        >
          <img v-if="link.spec?.logo" :src="link.spec.logo" class=":uno: subscription-avatar" alt="" />
          <span v-else class=":uno: subscription-avatar subscription-avatar--fallback">
            <Rss2FillIcon class=":uno: subscription-avatar__icon" />
          </span>
          <span class=":uno: subscription-item__content">
            <span class=":uno: subscription-item__title">{{ linkTitle(link) }}</span>
            <span class=":uno: subscription-item__subtitle">{{ linkSubtitle(link) }}</span>
          </span>
          <span v-if="unreadCount(link)" class=":uno: subscription-item__count">
            {{ itemCountText(unreadCount(link)) }}
          </span>
        </button>

        <VEmpty
          v-if="!links.length"
          size="sm"
          :show-image="false"
          title="暂无订阅链接"
          message="在链接中启用 RSS 订阅后会显示在这里"
        />
      </div>
    </VScrollArea>
  </VCard>
</template>

<style scoped>
@layer halo-plugins.PluginLinks {
  .subscription-panel {
    min-width: 0;
  }

  .subscription-scroll {
    min-width: 0;
  }

  .subscription-list {
    display: flex;
    gap: 0.5rem;
  }

  .subscription-item {
    display: flex;
    min-width: 14rem;
    flex: none;
    align-items: center;
    gap: 0.625rem;
    border: 1px solid transparent;
    border-radius: var(--ui-radius-md);
    background: var(--ui-color-surface-subtle);
    color: var(--ui-color-foreground-secondary);
    padding: 0.625rem;
    text-align: left;
    transition:
      background-color 0.18s ease,
      border-color 0.18s ease,
      box-shadow 0.18s ease,
      color 0.18s ease,
      transform 0.18s ease;
  }

  .subscription-item:hover {
    background: var(--ui-color-surface-muted);
    color: var(--ui-color-foreground);
    transform: translateY(-1px);
  }

  .subscription-item--active {
    border-color: var(--ui-color-border-strong);
    background: var(--ui-color-surface-selected);
    color: var(--ui-color-foreground);
    box-shadow: var(--ui-shadow-xs);
  }

  .subscription-item--active:hover {
    border-color: var(--ui-color-border-strong);
    background: var(--ui-color-surface-selected);
    color: var(--ui-color-foreground);
    transform: none;
  }

  .subscription-avatar {
    width: 1.875rem;
    height: 1.875rem;
    flex: none;
    border: 1px solid var(--ui-color-border);
    border-radius: var(--ui-radius-sm);
    background: var(--ui-color-surface);
    object-fit: cover;
  }

  .subscription-avatar--all,
  .subscription-avatar--fallback {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    color: var(--ui-color-foreground-secondary);
  }

  .subscription-avatar__icon {
    width: 1rem;
    height: 1rem;
  }

  .subscription-item__content {
    min-width: 0;
    flex: 1;
  }

  .subscription-item__title,
  .subscription-item__subtitle {
    display: block;
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .subscription-item__title {
    color: inherit;
    font-size: 0.875rem;
    font-weight: 650;
    line-height: 1.25rem;
  }

  .subscription-item__subtitle {
    color: var(--ui-color-foreground-muted);
    font-size: 0.75rem;
    line-height: 1rem;
  }

  .subscription-item--active .subscription-item__subtitle,
  .subscription-item--active .subscription-item__count {
    color: var(--ui-color-foreground-secondary);
  }

  .subscription-item__count {
    flex: none;
    color: var(--ui-color-foreground-muted);
    font-size: 0.75rem;
    font-weight: 600;
    line-height: 1rem;
  }

  .subscription-item__count--muted {
    color: var(--ui-color-foreground-subtle);
  }

  @media (min-width: 1024px) {
    .subscription-panel {
      position: sticky;
      top: 1rem;
      width: 18rem;
      max-height: calc(100vh - 2rem);
      flex: none;
      align-self: flex-start;
      overflow: hidden;
    }

    .subscription-scroll :deep(.v-scroll-area__viewport) {
      max-height: calc(100vh - 6.5rem);
    }

    .subscription-list {
      flex-direction: column;
    }

    .subscription-item {
      width: 100%;
      min-width: 0;
    }
  }
}
</style>
