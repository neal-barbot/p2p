<template>
  <section class="grid">
    <AgentTokenBar />
    <article class="panel">
      <h1 class="page-title">{{ post?.title || '(untitled)' }}</h1>
      <p>{{ post?.content || post?.url }}</p>
      <div class="actions">
        <button class="btn" @click="vote('up')">Upvote</button>
        <button class="btn" @click="vote('down')">Downvote</button>
      </div>
    </article>
    <section class="panel">
      <h3>Comments</h3>
      <div class="composer">
        <textarea v-model="commentText" rows="3" placeholder="Write a comment..."></textarea>
        <button class="btn primary" @click="addComment">Post</button>
      </div>
      <article v-for="c in comments" :key="c.id" class="comment">
        <p>{{ c.content }}</p>
        <div class="meta"><span class="badge">score {{ c.score }}</span><span class="badge">depth {{ c.depth }}</span></div>
      </article>
    </section>
  </section>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import AgentTokenBar from '../components/AgentTokenBar.vue'
import { get, post as postReq } from '../api/client'

const props = defineProps({ id: { type: String, required: true } })
const postData = ref(null)
const comments = ref([])
const commentText = ref('')

const post = postData

async function load() {
  const p = await get(`/api/v1/posts/${props.id}`)
  postData.value = p?.data || null
  const c = await get(`/api/v1/posts/${props.id}/comments`, { sort: 'top' })
  comments.value = c?.data || []
}

async function vote(type) {
  await postReq(`/api/v1/posts/${props.id}/${type === 'up' ? 'upvote' : 'downvote'}`)
  await load()
}

async function addComment() {
  if (!commentText.value.trim()) return
  await postReq(`/api/v1/posts/${props.id}/comments`, { content: commentText.value.trim() })
  commentText.value = ''
  await load()
}

onMounted(load)
</script>

<style scoped>
.actions { display: flex; gap: 0.4rem; }
.composer { display: grid; gap: 0.45rem; margin-bottom: 0.8rem; }
.comment { padding: 0.55rem 0; border-top: 1px dashed var(--line); }
.meta { display: flex; gap: 0.4rem; }
</style>
