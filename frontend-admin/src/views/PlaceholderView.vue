<script setup lang="ts">
import { useRoute } from 'vue-router'

const route = useRoute()
</script>

<template>
  <el-empty :description="`${String(route.meta.title ?? '业务页面')} 待业务迭代实现`" />
</template>
