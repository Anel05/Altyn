import {setGlobalOptions} from "firebase-functions";
import {onCall, HttpsError} from "firebase-functions/v2/https";
import {initializeApp} from "firebase-admin/app";
import {getFirestore} from "firebase-admin/firestore";
import {logger} from "firebase-functions";

initializeApp();

const db = getFirestore();

setGlobalOptions({
  maxInstances: 10,
  region: "me-central2",
});

interface CartItem {
  productId: string;
  quantity: number;
}

interface ProductData {
  productId: string;
  sellerId: string;
  storeId: string;
  name: string;
  price: number;
  stock: number;
  images?: string[];
  orderCount?: number;
  isActive: boolean;
}

interface OrderItem {
  productId: string;
  name: string;
  price: number;
  quantity: number;
  imageUrl: string;
}

interface PreparedProduct {
  reference: FirebaseFirestore.DocumentReference;
  product: ProductData;
  quantity: number;
}

export const createOrders = onCall(
  async (request) => {
    // 1. Проверяем авторизацию
    if (!request.auth) {
      throw new HttpsError(
        "unauthenticated",
        "You must be authenticated to create an order."
      );
    }

    const buyerId = request.auth.uid;
    const address = request.data?.address;

    if (typeof address !== "string" || address.trim().length === 0) {
      throw new HttpsError(
        "invalid-argument",
        "Delivery address cannot be empty."
      );
    }

    if (address.trim().length > 500) {
      throw new HttpsError(
        "invalid-argument",
        "Delivery address is too long."
      );
    }

    const cartReference = db.collection("carts").doc(buyerId);

    try {
      const result = await db.runTransaction(async (transaction) => {
        // 2. Получаем корзину текущего пользователя
        const cartSnapshot = await transaction.get(cartReference);

        if (!cartSnapshot.exists) {
          throw new HttpsError(
            "not-found",
            "Shopping cart not found."
          );
        }

        const cartData = cartSnapshot.data();

        if (!cartData || cartData.buyerId !== buyerId) {
          throw new HttpsError(
            "permission-denied",
            "Cart ownership verification failed."
          );
        }

        const cartItems = cartData.items as CartItem[];

        if (!Array.isArray(cartItems) || cartItems.length === 0) {
          throw new HttpsError(
            "failed-precondition",
            "Shopping cart is empty."
          );
        }

        // 3. Проверяем и объединяем повторяющиеся товары
        const quantities = new Map<string, number>();

        for (const item of cartItems) {
          if (
            !item ||
            typeof item.productId !== "string" ||
            item.productId.trim().length === 0 ||
            !Number.isSafeInteger(item.quantity) ||
            item.quantity <= 0
          ) {
            throw new HttpsError(
              "invalid-argument",
              "Invalid cart item."
            );
          }

          const newQuantity =
            (quantities.get(item.productId) ?? 0) + item.quantity;

          if (!Number.isSafeInteger(newQuantity)) {
            throw new HttpsError(
              "invalid-argument",
              "Invalid product quantity."
            );
          }

          quantities.set(item.productId, newQuantity);
        }

        if (quantities.size > 100) {
          throw new HttpsError(
            "invalid-argument",
            "Too many different products in one order."
          );
        }

        // 4. Получаем актуальные товары из Firestore
        const preparedProducts: PreparedProduct[] = [];

        for (const [productId, quantity] of quantities.entries()) {
          const productReference =
            db.collection("products").doc(productId);

          const productSnapshot =
            await transaction.get(productReference);

          if (!productSnapshot.exists) {
            throw new HttpsError(
              "not-found",
              `Product ${productId} not found.`
            );
          }

          const product = productSnapshot.data() as ProductData;

          if (
            product.productId !== productId ||
            typeof product.sellerId !== "string" ||
            typeof product.storeId !== "string" ||
            product.sellerId.length === 0 ||
            product.storeId !== product.sellerId ||
            typeof product.name !== "string" ||
            product.name.trim().length === 0 ||
            typeof product.price !== "number" ||
            !Number.isFinite(product.price) ||
            product.price < 0 ||
            !Number.isSafeInteger(product.stock) ||
            product.stock < 0 ||
            typeof product.isActive !== "boolean"
          ) {
            throw new HttpsError(
              "failed-precondition",
              `Product ${productId} has invalid data.`
            );
          }

          if (!product.isActive) {
            throw new HttpsError(
              "failed-precondition",
              `${product.name} is unavailable.`
            );
          }

          if (product.stock < quantity) {
            throw new HttpsError(
              "failed-precondition",
              `Not enough stock for ${product.name}.`
            );
          }

          preparedProducts.push({
            reference: productReference,
            product,
            quantity,
          });
        }

        // 5. Проверяем существование магазинов и владельцев
        const sellerIds = [
          ...new Set(
            preparedProducts.map((item) => item.product.sellerId)
          ),
        ];

        for (const sellerId of sellerIds) {
          const storeReference =
            db.collection("stores").doc(sellerId);

          const storeSnapshot =
            await transaction.get(storeReference);

          if (!storeSnapshot.exists) {
            throw new HttpsError(
              "failed-precondition",
              `Store for seller ${sellerId} does not exist.`
            );
          }

          const store = storeSnapshot.data();

          if (
            !store ||
            store.ownerId !== sellerId ||
            store.storeId !== sellerId
          ) {
            throw new HttpsError(
              "permission-denied",
              "Store ownership verification failed."
            );
          }
        }

        // 6. Разделяем товары по продавцам
        const productsBySeller = new Map<string, PreparedProduct[]>();

        for (const item of preparedProducts) {
          const sellerId = item.product.sellerId;

          const sellerItems = productsBySeller.get(sellerId) ?? [];

          sellerItems.push(item);

          productsBySeller.set(sellerId, sellerItems);
        }

        // 7. Формируем отдельные заказы для каждого продавца
        const createdOrders = [];

        for (const [sellerId, sellerProducts] of productsBySeller) {
          const orderItems: OrderItem[] = sellerProducts.map(
            ({product, quantity}) => ({
              productId: product.productId,
              name: product.name,
              price: product.price,
              quantity,
              imageUrl: product.images?.[0] ?? "",
            })
          );

          const total = orderItems.reduce(
            (sum, item) => sum + item.price * item.quantity,
            0
          );

          if (!Number.isFinite(total)) {
            throw new HttpsError(
              "failed-precondition",
              "Invalid order total."
            );
          }

          const orderReference = db.collection("orders").doc();

          const order = {
            orderId: orderReference.id,
            buyerId,
            sellerId,
            items: orderItems,
            total,
            address: address.trim(),
            status: "PENDING",
            createdAt: Date.now(),
          };

          createdOrders.push({
            reference: orderReference,
            data: order,
          });
        }

        // 8. Списываем остатки товаров
        for (const item of preparedProducts) {
          transaction.update(item.reference, {
            stock: item.product.stock - item.quantity,
            orderCount: (item.product.orderCount ?? 0) + item.quantity,
          });
        }

        // 9. Сохраняем все заказы
        for (const order of createdOrders) {
          transaction.set(order.reference, order.data);
        }

        // 10. Очищаем корзину
        transaction.set(cartReference, {
          buyerId,
          items: [],
          updatedAt: Date.now(),
        });

        // 11. Возвращаем результат Android-приложению
        return {
          orders: createdOrders.map((order) => order.data),
          totalOrders: createdOrders.length,
        };
      });

      logger.info("Orders created successfully", {
        buyerId,
        totalOrders: result.totalOrders,
      });

      return result;
    } catch (error) {
      if (error instanceof HttpsError) {
        throw error;
      }

      logger.error("Failed to create orders", {
        buyerId,
        error,
      });

      throw new HttpsError(
        "internal",
        "Failed to create orders. Please try again."
      );
    }
  }
);

export const cancelOrder = onCall(async (request) => {
  if (!request.auth) throw new HttpsError("unauthenticated", "Sign in to cancel an order.");
  const buyerId = request.auth.uid;
  const orderId = request.data?.orderId;
  if (typeof orderId !== "string" || !orderId) {
    throw new HttpsError("invalid-argument", "Provide an order ID.");
  }

  const orderRef = db.collection("orders").doc(orderId);
  await db.runTransaction(async (tx) => {
    const orderSnap = await tx.get(orderRef);
    if (!orderSnap.exists || orderSnap.get("buyerId") !== buyerId) {
      throw new HttpsError("permission-denied", "This order does not belong to you.");
    }
    if (orderSnap.get("status") !== "PENDING") {
      throw new HttpsError("failed-precondition", "Only pending orders can be cancelled.");
    }

    const items = orderSnap.get("items") as Array<{productId?: unknown; quantity?: unknown}>;
    if (!Array.isArray(items) || items.length === 0) {
      throw new HttpsError("failed-precondition", "This order has no valid items.");
    }
    const quantities = new Map<string, number>();
    for (const item of items) {
      if (typeof item.productId !== "string" || !Number.isSafeInteger(item.quantity) || Number(item.quantity) <= 0) {
        throw new HttpsError("failed-precondition", "This order contains an invalid item.");
      }
      quantities.set(item.productId, (quantities.get(item.productId) ?? 0) + Number(item.quantity));
    }

    const products: Array<{
      reference: FirebaseFirestore.DocumentReference;
      stock: number;
      orderCount: number;
      quantity: number;
    }> = [];
    for (const [productId, quantity] of quantities) {
      const productRef = db.collection("products").doc(productId);
      const productSnap = await tx.get(productRef);
      if (!productSnap.exists) throw new HttpsError("not-found", "An ordered product no longer exists.");
      products.push({
        reference: productRef,
        stock: Number(productSnap.get("stock") ?? 0),
        orderCount: Number(productSnap.get("orderCount") ?? 0),
        quantity,
      });
    }

    for (const product of products) {
      tx.update(product.reference, {
        stock: product.stock + product.quantity,
        orderCount: Math.max(0, product.orderCount - product.quantity),
      });
    }
    tx.update(orderRef, {status: "CANCELLED"});
  });

  return {orderId, status: "CANCELLED"};
});

export const createReview = onCall(async (request) => {
  if (!request.auth) throw new HttpsError("unauthenticated", "Sign in to leave a review.");
  const buyerId=request.auth.uid;
  const {orderId,productId,rating,text}=request.data ?? {};
  if(typeof orderId!=="string" || !orderId || typeof productId!=="string" || !productId ||
    !Number.isInteger(rating) || rating<1 || rating>5 || typeof text!=="string" || !text.trim() || text.trim().length>2000) {
    throw new HttpsError("invalid-argument","Provide an order, product, rating from 1 to 5, and review text.");
  }
  const orderRef=db.collection("orders").doc(orderId);
  const productRef=db.collection("products").doc(productId);
  const reviewId=`${orderId}_${productId}`;
  const reviewRef=db.collection("reviews").doc(reviewId);
  return db.runTransaction(async (tx)=>{
    const [orderSnap,productSnap,reviewSnap]=await Promise.all([tx.get(orderRef),tx.get(productRef),tx.get(reviewRef)]);
    if(!orderSnap.exists || orderSnap.get("buyerId")!==buyerId) throw new HttpsError("permission-denied","This order does not belong to you.");
    if(orderSnap.get("status")!=="DELIVERED") throw new HttpsError("failed-precondition","You can review only delivered orders.");
    const items=orderSnap.get("items") as Array<{productId?:string}>;
    if(!Array.isArray(items) || !items.some(item=>item.productId===productId)) throw new HttpsError("failed-precondition","The product is not part of this order.");
    if(!productSnap.exists) throw new HttpsError("not-found","Product not found.");
    if(reviewSnap.exists) throw new HttpsError("already-exists","You already reviewed this product for this order.");
    const storeId=productSnap.get("storeId");
    if(typeof storeId!=="string" || !storeId) throw new HttpsError("failed-precondition","Product has no valid store.");
    const storeRef=db.collection("stores").doc(storeId);
    const storeSnap=await tx.get(storeRef);
    if(!storeSnap.exists) throw new HttpsError("failed-precondition","Store not found.");
    const storeProducts=await tx.get(db.collection("products").where("storeId","==",storeId));
    let previousStoreCount=0;
    let previousStoreRatingTotal=0;
    storeProducts.docs.forEach((storeProduct)=>{
      const productCount=Number(storeProduct.get("reviewCount") ?? 0);
      const productAverage=Number(storeProduct.get("rating") ?? 0);
      previousStoreCount+=productCount;
      previousStoreRatingTotal+=productAverage*productCount;
    });
    const storeCount=previousStoreCount+1;
    const storeAverage=(previousStoreRatingTotal+rating)/storeCount;
    const previousAverage=Number(productSnap.get("rating") ?? 0);
    const previousCount=Number(productSnap.get("reviewCount") ?? 0);
    const count=previousCount+1;
    const average=((previousAverage*previousCount)+rating)/count;
    tx.create(reviewRef,{reviewId,orderId,productId,buyerId,rating,text:text.trim(),createdAt:Date.now()});
    tx.update(productRef,{rating:average,reviewCount:count});
    tx.update(storeRef,{rating:storeAverage,reviewCount:storeCount});
    return {reviewId,rating:average,reviewCount:count,storeRating:storeAverage,storeReviewCount:storeCount};
  });
});
