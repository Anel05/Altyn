package kz.altyn.market.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kz.altyn.market.data.model.Review
import kz.altyn.market.data.repository.ReviewRepository
import kz.altyn.market.data.repository.ProductRepository

data class ReviewUiState(
    val isLoading: Boolean = false,
    val reviews: List<Review> = emptyList(),
    val averageRating: Double = 0.0,
    val reviewCount: Int = 0,
    val error: String? = null,
    val isSuccess: Boolean = false
)

class ReviewViewModel(
    private val repository: ReviewRepository = ReviewRepository(),
    private val products: ProductRepository = ProductRepository()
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
                val product = products.getProductById(productId)
                    ?: throw IllegalStateException("Product is not available")

                _uiState.value = ReviewUiState(
                    averageRating = product.rating,
                    reviewCount = product.reviewCount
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

                val product = products.getProductById(review.productId)
                    ?: throw IllegalStateException("Product is not available")

                _uiState.value = ReviewUiState(
                    averageRating = product.rating,
                    reviewCount = product.reviewCount,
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
