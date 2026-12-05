package kz.altyn.market.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kz.altyn.market.data.model.Review
import kz.altyn.market.data.repository.ReviewRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class ReviewUiState(
    val isLoading: Boolean = false,
    val reviews: List<Review> = emptyList(),
    val averageRating: Double = 0.0,
    val error: String? = null,
    val isSuccess: Boolean = false
)

class ReviewViewModel(
    private val repository: ReviewRepository = ReviewRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReviewUiState())
    val uiState: StateFlow<ReviewUiState> = _uiState

    // Загрузка отзывов товара
    fun loadProductReviews(productId: String) {
        viewModelScope.launch {
            _uiState.value = ReviewUiState(isLoading = true)

            try {
                val reviews =
                    repository.getProductReviews(productId)

                val averageRating =
                    if (reviews.isEmpty()) 0.0
                    else reviews.map { it.rating }.average()

                _uiState.value = ReviewUiState(
                    reviews = reviews,
                    averageRating = averageRating
                )
            } catch (e: Exception) {
                setError(e, "Failed to load reviews")
            }
        }
    }

    // Добавление отзыва
    fun addReview(review: Review) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )

            try {
                repository.addReview(review)

                val reviews =
                    repository.getProductReviews(review.productId)

                _uiState.value = ReviewUiState(
                    reviews = reviews,
                    averageRating = if (reviews.isEmpty()) {
                        0.0
                    } else {
                        reviews.map { it.rating }.average()
                    },
                    isSuccess = true
                )
            } catch (e: Exception) {
                setError(e, "Failed to add review")
            }
        }
    }

    // Отзывы покупателя
    fun loadBuyerReviews(buyerId: String) {
        viewModelScope.launch {
            _uiState.value = ReviewUiState(isLoading = true)

            try {
                val reviews =
                    repository.getBuyerReviews(buyerId)

                _uiState.value = ReviewUiState(
                    reviews = reviews
                )
            } catch (e: Exception) {
                setError(e, "Failed to load buyer reviews")
            }
        }
    }

    private fun setError(
        exception: Exception,
        defaultMessage: String
    ) {
        _uiState.value = _uiState.value.copy(
            isLoading = false,
            error = exception.localizedMessage ?: defaultMessage
        )
    }
}
