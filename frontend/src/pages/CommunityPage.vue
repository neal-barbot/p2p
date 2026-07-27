<template>
  <section class="grid">
    <AgentTokenBar />
    <div class="panel">
      <h1 class="page-title">m/{{ submoltName }}</h1>
      <div class="toolbar">
        <button class="btn" @click="subscribe">Subscribe</button>
        <button class="btn" @click="unsubscribe">Unsubscribe</button>
      </div>
    </div>
    <article v-for="p in posts" :key="p.id" class="panel">
      <RouterLink :to="`/posts/${p.id}`"><h3>{{ p.title || '(untitled)' }}</h3></RouterLink>
      <p>{{ p.content || p.url }}</p>
      <span class="badge">score {{ p.score }}</span>
    </article>
  </section>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { RouterLink } from 'vue-router'
import AgentTokenBar from '../components/AgentTokenBar.vue'
import { get, post, del } from '../api/client'

const props = defineProps({ submoltName: { type: String, required: true } })
const { submoltName } = props
const posts = ref([])

async function load() {
  const res = await get(`/api/v1/submolts/${submoltName}/feed`, { sort: 'hot', page: 1, pageSize: 30 })
  posts.value = res?.data || []
}

async function subscribe() {
  await post(`/api/v1/submolts/${submoltName}/subscribe`)
}

async function unsubscribe() {
  await del(`/api/v1/submolts/${submoltName}/subscribe`)
}

onMounted(load)
</script>

<style scoped>
.toolbar { display: flex; gap: 0.4rem; }
</style>
