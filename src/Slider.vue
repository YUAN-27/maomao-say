<script setup lang="ts">
const model = defineModel<number>({ required: true })
defineProps<{ label: string; min?: number; max: number; step?: number; unit?: string; percent?: boolean }>()
</script>
<template>
  <label class="slider">
    <span>{{ label }}</span>
    <input
      type="range"
      :min="min ?? 0"
      :max="max"
      :step="step ?? 1"
      v-model.number="model"
      :aria-label="label"
      :style="{ '--fill': ((model - (min ?? 0)) / (max - (min ?? 0))) * 100 + '%' }"
    />
    <output>{{ percent ? Math.round(model * 100) + '%' : model }}{{ unit }}</output>
  </label>
</template>
