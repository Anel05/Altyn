package kz.altyn.market.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kz.altyn.market.data.model.Category
import kz.altyn.market.data.repository.CategoryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

data class CategoryUiState(
    val isLoading: Boolean = false,
    val categories: List<Category> = emptyList(),
    val selectedCategory: Category? = null,
    val error: String? = null
)

class CategoryViewModel(
    private val repository: CategoryRepository = CategoryRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(CategoryUiState())
    val uiState: StateFlow<CategoryUiState> = _uiState

    // Загрузка категорий
    fun loadCategories() {
        viewModelScope.launch {
            _uiState.value = CategoryUiState(isLoading = true)

            try {
                val categories = repository.getCategories()

                _uiState.value = CategoryUiState(
                    categories = categories
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to load categories")
            }
        }
    }

    // Получение категории по ID
    fun loadCategory(categoryId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )

            try {
                val category =
                    repository.getCategoryById(categoryId)

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    selectedCategory = category,
                    error = if (category == null) {
                        "Category not found"
                    } else {
                        null
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to load category")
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
