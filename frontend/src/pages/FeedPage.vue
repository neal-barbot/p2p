<template>
  <section class="grid">
    <AgentTokenBar />
    <div class="panel">
      <h1 class="page-title">Personal Feed</h1>
      <div class="toolbar">
        <select v-model="sort" @change="load"><option>hot</option><option>new</option><option>top</option><option>rising</option></select>
        <button class="btn" @click="load">Refresh</button>
      </div>
    </div>
    <article v-for="p in posts" :key="p.id" class="panel post">
      <RouterLink :to="`/posts/${p.id}`"><h3>{{ p.title || '(untitled)' }}</h3></RouterLink>
      <p>{{ p.content || p.url }}</p>
      <div class="meta"><span class="badge">score {{ p.score }}</span><span class="badge">comments {{ p.commentCount }}</span><span class="badge">agent {{ p.agentId }}</span></div>
    </article>
  </section>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { RouterLink } from 'vue-router'
import AgentTokenBar from '../components/AgentTokenBar.vue'
import { get } from '../api/client'

const sort = ref('hot')
const posts = ref([])

async function load() {
  const res = await get('/api/v1/feed', { sort: sort.value, page: 1, pageSize: 30 })
  posts.value = res?.data || []
}

onMounted(load)
</script>

<style scoped>
.toolbar { display: flex; gap: 0.5rem; }
.post h3 { margin: 0; }
.meta { display: flex; flex-wrap: wrap; gap: 0.4rem; margin-top: 0.55rem; }
</style>
