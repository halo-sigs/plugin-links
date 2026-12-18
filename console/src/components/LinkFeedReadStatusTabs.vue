<script lang="ts" setup>
import type { LinkFeedReadStatus } from "@/composables/use-link-feed";
import { VSegmentedControl } from "@halo-dev/components";

defineProps<{
  selectedStatus: LinkFeedReadStatus;
}>();

const emit = defineEmits<{
  (event: "select", status: LinkFeedReadStatus): void;
}>();

const tabs: { label: string; value: LinkFeedReadStatus }[] = [
  {
    label: "全部",
    value: "",
  },
  {
    label: "未读",
    value: "unread",
  },
  {
    label: "已读",
    value: "read",
  },
];
</script>

<template>
  <VSegmentedControl
    :model-value="selectedStatus"
    :options="tabs"
    size="sm"
    aria-label="阅读状态"
    @update:model-value="emit('select', $event)"
  />
</template>
