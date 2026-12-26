import { defineStore } from 'pinia'
import { ref } from 'vue'

export const useAppStore = defineStore('app', () => {
  const collapsed = ref(false)
  const channel = ref<'platform' | 'tenant'>('tenant')

  function toggleCollapsed() {
    collapsed.value = !collapsed.value
  }

  function setChannel(next: 'platform' | 'tenant') {
    channel.value = next
  }

  return { collapsed, channel, toggleCollapsed, setChannel }
})
