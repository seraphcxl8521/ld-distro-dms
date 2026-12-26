import { defineStore } from 'pinia'
import { ref } from 'vue'
import { fetchProfile, type DistributorProfile } from '@/api/distributor'

export const useDistributorStore = defineStore('distributor', () => {
  const profile = ref<DistributorProfile | null>(null)
  const loading = ref(false)
  const errorMessage = ref('')

  async function loadProfile() {
    loading.value = true
    errorMessage.value = ''
    try {
      profile.value = await fetchProfile()
    } catch (error) {
      errorMessage.value = error instanceof Error ? error.message : '加载失败'
    } finally {
      loading.value = false
    }
  }

  return { profile, loading, errorMessage, loadProfile }
})
