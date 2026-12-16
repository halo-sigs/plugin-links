<script lang="ts" setup>
import { getParsedItemStatusMeta, type ParsedItem } from "@/composables/use-link-import";
import { VCard, VTag } from "@halo-dev/components";
import { computed } from "vue";

const items = defineModel<ParsedItem[]>("items", { required: true });

const allItemsChecked = computed(() => items.value.length > 0 && items.value.every((item) => item.checked));
const isPartiallyChecked = computed(() => {
  const checkedCount = items.value.filter((item) => item.checked).length;
  return checkedCount > 0 && checkedCount < items.value.length;
});
const statusMetaMap = computed(() => {
  return new Map(items.value.map((item) => [item.id, getParsedItemStatusMeta(item)]));
});

function getStatusMeta(item: ParsedItem) {
  return statusMetaMap.value.get(item.id) || getParsedItemStatusMeta(item);
}

function hasError(item: ParsedItem) {
  return getStatusMeta(item).tone === "error";
}

function handleToggleAll(e: Event) {
  const checked = (e.target as HTMLInputElement).checked;
  items.value.forEach((item) => (item.checked = checked));
}

function statusToneColor(item: ParsedItem): "primary" | "success" | "danger" | "neutral" {
  switch (getStatusMeta(item).tone) {
    case "scraping":
      return "primary";
    case "success":
      return "success";
    case "error":
      return "danger";
    default:
      return "neutral";
  }
}
</script>

<template>
  <div class=":uno: md:hidden space-y-3">
    <label class=":uno: flex items-center gap-2 text-sm">
      <input
        type="checkbox"
        :checked="allItemsChecked"
        :indeterminate.prop="isPartiallyChecked"
        class=":uno: h-4 w-4"
        @change="handleToggleAll"
      />
      <span>全选</span>
    </label>

    <VCard
      v-for="item in items"
      :key="item.id"
      variant="soft"
      :class="{
        ':uno: opacity-50': !item.checked,
        ':uno: bg-danger-soft!': hasError(item),
      }"
    >
      <div class=":uno: space-y-3">
        <div class=":uno: flex items-start justify-between gap-3">
          <input v-model="item.checked" type="checkbox" class=":uno: mt-1 h-4 w-4" />
          <VTag
            :color="statusToneColor(item)"
            variant="soft"
            size="sm"
            max-width="100%"
            :title="getStatusMeta(item).label"
          >
            {{ getStatusMeta(item).label }}
          </VTag>
        </div>

        <FormKit
          v-model="item.displayName"
          :id="`displayName-mobile-${item.id}`"
          :name="`displayName-mobile-${item.id}`"
          type="text"
          placeholder="名称"
          :classes="{
            outer: '!py-0',
            wrapper: '!mb-0',
            input: hasError(item) ? '!border-danger' : '',
          }"
        />
        <FormKit
          v-model="item.url"
          :id="`url-mobile-${item.id}`"
          :name="`url-mobile-${item.id}`"
          type="text"
          placeholder="URL"
          :classes="{
            outer: '!py-0',
            wrapper: '!mb-0',
            input: hasError(item) ? '!border-danger' : '',
          }"
        />
        <FormKit
          v-model="item.description"
          :id="`description-mobile-${item.id}`"
          :name="`description-mobile-${item.id}`"
          type="text"
          placeholder="描述"
          :classes="{
            outer: '!py-0',
            wrapper: '!mb-0',
          }"
        />
        <FormKit
          v-model="item.logo"
          :id="`logo-mobile-${item.id}`"
          :name="`logo-mobile-${item.id}`"
          type="text"
          placeholder="图标 URL"
          :classes="{
            outer: '!py-0',
            wrapper: '!mb-0',
          }"
        />
      </div>
    </VCard>
  </div>

  <div class=":uno: hidden md:block">
    <VCard flush shadow="never">
      <div class=":uno: overflow-x-auto">
        <table class=":uno: min-w-[820px] w-full table-fixed divide-y divide-border">
          <thead class=":uno: bg-surface-subtle">
            <tr>
              <th
                class=":uno: w-10 px-3 py-2 text-left text-xs text-foreground-muted font-medium tracking-wider uppercase"
              >
                <input
                  type="checkbox"
                  :checked="allItemsChecked"
                  :indeterminate.prop="isPartiallyChecked"
                  class=":uno: h-4 w-4"
                  @change="handleToggleAll"
                />
              </th>
              <th
                class=":uno: w-[260px] px-3 py-2 text-left text-xs text-foreground-muted font-medium tracking-wider uppercase"
              >
                名称
              </th>
              <th
                class=":uno: w-[360px] px-3 py-2 text-left text-xs text-foreground-muted font-medium tracking-wider uppercase"
              >
                URL
              </th>
              <th
                class=":uno: w-[160px] px-3 py-2 text-left text-xs text-foreground-muted font-medium tracking-wider uppercase"
              >
                状态
              </th>
            </tr>
          </thead>
          <tbody class=":uno: bg-surface divide-y divide-border">
            <tr
              v-for="item in items"
              :key="item.id"
              :class="{
                ':uno: opacity-50': !item.checked,
                ':uno: bg-danger-soft': hasError(item),
              }"
            >
              <td class=":uno: px-3 py-3 align-top">
                <input v-model="item.checked" type="checkbox" class=":uno: h-4 w-4" />
              </td>
              <td class=":uno: px-3 py-3 align-top">
                <FormKit
                  v-model="item.displayName"
                  :id="`displayName-${item.id}`"
                  :name="`displayName-${item.id}`"
                  type="text"
                  :classes="{
                    outer: '!py-0',
                    wrapper: '!mb-0',
                    input: hasError(item) ? '!border-danger' : '',
                  }"
                />
                <FormKit
                  v-model="item.description"
                  :id="`description-${item.id}`"
                  :name="`description-${item.id}`"
                  type="text"
                  placeholder="描述"
                  :classes="{
                    outer: '!py-0 !mt-1',
                    wrapper: '!mb-0',
                  }"
                />
              </td>
              <td class=":uno: px-3 py-3 align-top">
                <FormKit
                  v-model="item.url"
                  :id="`url-${item.id}`"
                  :name="`url-${item.id}`"
                  type="text"
                  :classes="{
                    outer: '!py-0',
                    wrapper: '!mb-0',
                    input: hasError(item) ? '!border-danger' : '',
                  }"
                />
                <FormKit
                  v-model="item.logo"
                  :id="`logo-${item.id}`"
                  :name="`logo-${item.id}`"
                  type="text"
                  placeholder="图标 URL"
                  :classes="{
                    outer: '!py-0 !mt-1',
                    wrapper: '!mb-0',
                  }"
                />
              </td>
              <td class=":uno: px-3 py-3 align-top">
                <VTag
                  :color="statusToneColor(item)"
                  variant="soft"
                  size="sm"
                  max-width="100%"
                  :title="getStatusMeta(item).label"
                >
                  {{ getStatusMeta(item).label }}
                </VTag>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </VCard>
  </div>
</template>
