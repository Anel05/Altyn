package kz.altyn.market.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

/**
 * Переписка с ИИ-помощником по подаркам: один документ users/{uid}/assistant/chat
 * со списком последних сообщений (до 40). Так чат сохраняется у каждого пользователя
 * и возвращается после повторного входа, в том числе на другом телефоне.
 */
class ChatRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {

    private fun chatDoc(uid: String) =
        firestore.collection("users").document(uid).collection("assistant").document("chat")

    /** Сообщения текущего пользователя (пусто, если не вошёл или чата ещё нет). */
    suspend fun load(): List<Map<String, Any?>> {
        val uid = auth.currentUser?.uid ?: return emptyList()
        val snapshot = chatDoc(uid).get().await()
        @Suppress("UNCHECKED_CAST")
        return (snapshot.get("messages") as? List<Map<String, Any?>>).orEmpty()
    }

    /** Сохранить последние сообщения (старые сверх лимита отбрасываются). */
    suspend fun save(messages: List<Map<String, Any?>>) {
        val uid = auth.currentUser?.uid ?: return
        chatDoc(uid).set(
            mapOf(
                "messages" to messages.takeLast(MAX_MESSAGES),
                "updatedAt" to System.currentTimeMillis()
            )
        ).await()
    }

    /** Удалить переписку (например, кнопкой «Очистить чат»). */
    suspend fun clear() {
        val uid = auth.currentUser?.uid ?: return
        chatDoc(uid).delete().await()
    }

    companion object {
        const val MAX_MESSAGES = 40
    }
}
