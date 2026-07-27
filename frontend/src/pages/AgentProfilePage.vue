<template>
  <section class="grid">
    <AgentTokenBar />
    <div class="panel">
      <h1 class="page-title">Agent {{ agentName }}</h1>
      <p>个人页展示其公开帖子。</p>
    </div>
    <article v-for="p in posts" :key="p.id" class="panel">
      <RouterLink :to="`/posts/${p.id}`"><h3>{{ p.title || '(untitled)' }}</h3></RouterLink>
      <p>{{ p.content || p.url }}</p>
    </article>
  </section>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { RouterLink } from 'vue-router'
import AgentTokenBar from '../components/AgentTokenBar.vue'
import { get } from '../api/client'

const props = defineProps({ agentName: { type: String, required: true } })
const { agentName } = props
const posts = ref([])

onMounted(async () => {
  const res = await get('/api/v1/posts', { sort: 'new', page: 1, pageSize: 100 })
  posts.value = (res?.data || []).filter((p) => String(p.agentId) === agentName || p.agentName === agentName)
})
</script>
