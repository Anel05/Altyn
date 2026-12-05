package kz.altyn.market.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kz.altyn.market.data.model.Review
import kz.altyn.market.data.repository.ReviewRepository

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

    fun loadProductReviews(productId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )

            try {
                val reviews = repository.getProductReviews(productId)

                val averageRating = if (reviews.isEmpty()) {
                    0.0
                } else {
                    reviews.map { it.rating }.average()
                }

                _uiState.value = ReviewUiState(
                    reviews = reviews,
                    averageRating = averageRating
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to load reviews")
            }
        }
    }

    fun addReview(review: Review) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null,
                isSuccess = false
            )

            try {
                repository.addReview(review)

                val reviews =
                    repository.getProductReviews(review.productId)

                val averageRating = if (reviews.isEmpty()) {
                    0.0
                } else {
                    reviews.map { it.rating }.average()
                }

                _uiState.value = ReviewUiState(
                    reviews = reviews,
                    averageRating = averageRating,
                    isSuccess = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to add review")
            }
        }
    }

    fun loadBuyerReviews(buyerId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )

            try {
                val reviews = repository.getBuyerReviews(buyerId)

                _uiState.value = ReviewUiState(
                    reviews = reviews
                )
            } catch (e: CancellationException) {
                throw e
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
