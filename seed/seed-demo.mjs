// Altyn: заливка демо-данных (магазины и товары) в Firestore.
//
// Пишет через обычные правила Firestore, как приложение: для каждого магазина
// создаётся демо-продавец (Email/Password), его магазин stores/{uid} и товары.
// Фото берутся из папки seed/images и загружаются в Cloudinary (как в Seller Studio).
//
// Запуск (из папки seed):
//   npm install
//   node seed-demo.mjs --dry-run   проверить данные и фото, ничего не записывая
//   node seed-demo.mjs             записать в Firebase
//
// Повторный запуск безопасен: существующие магазины и товары обновляются, а не дублируются.

import { readFile, readdir, writeFile, stat } from "node:fs/promises";
import { existsSync } from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const here = path.dirname(fileURLToPath(import.meta.url));
const DRY_RUN = process.argv.includes("--dry-run");
const PASSWORD = process.env.SEED_PASSWORD || "AltynDemo2026!";
const CLOUDINARY_URL = "https://api.cloudinary.com/v1_1/ffeykjz1/image/upload";
const UPLOAD_PRESET = "altyn_products";
const IMAGE_DIR = path.join(here, "images");
const CACHE_FILE = path.join(here, ".uploaded.json");
const IMAGE_EXT = [".jpg", ".jpeg", ".png", ".webp"];
const MIME = { ".jpg": "image/jpeg", ".jpeg": "image/jpeg", ".png": "image/png", ".webp": "image/webp" };
const CATEGORIES = ["beauty", "home", "style", "gifts", "jewelry", "kids", "sport", "food"];
const DAY = 24 * 60 * 60 * 1000;

// ---------- данные ----------
const data = JSON.parse(await readFile(path.join(here, "demo-data.json"), "utf8"));
validate(data);

// ---------- фото ----------
const imageFiles = existsSync(IMAGE_DIR) ? await readdir(IMAGE_DIR) : [];
const cache = existsSync(CACHE_FILE) ? JSON.parse(await readFile(CACHE_FILE, "utf8")) : {};
const missing = [];

/** Находит файлы images/<base>.jpg, <base>-2.jpg … <base>-5.jpg. */
function findImages(base) {
  const result = [];
  for (const suffix of ["", "-2", "-3", "-4", "-5"]) {
    const file = imageFiles.find((f) => {
      const ext = path.extname(f).toLowerCase();
      return IMAGE_EXT.includes(ext) && path.basename(f, path.extname(f)).toLowerCase() === base + suffix;
    });
    if (file) result.push(file);
  }
  return result;
}

async function uploadImage(file) {
  const full = path.join(IMAGE_DIR, file);
  const { mtimeMs, size } = await stat(full);
  if (size > 5 * 1024 * 1024) throw new Error(`${file}: больше 5 МБ, уменьшите фото`);
  const cacheKey = `${file}:${mtimeMs}`;
  if (cache[cacheKey]) return cache[cacheKey];

  const form = new FormData();
  form.append("upload_preset", UPLOAD_PRESET);
  form.append("folder", "altyn/products");
  const ext = path.extname(file).toLowerCase();
  form.append("file", new Blob([await readFile(full)], { type: MIME[ext] }), file);

  const response = await fetch(CLOUDINARY_URL, { method: "POST", body: form });
  const json = await response.json();
  if (!response.ok) throw new Error(`Cloudinary (${file}): ${json?.error?.message || response.status}`);

  cache[cacheKey] = json.secure_url;
  await writeFile(CACHE_FILE, JSON.stringify(cache, null, 2));
  return json.secure_url;
}

async function resolveImages(base) {
  const files = findImages(base);
  if (files.length === 0) {
    missing.push(base);
    return [];
  }
  if (DRY_RUN) return files.map((f) => `(файл) ${f}`);
  const urls = [];
  for (const file of files) urls.push(await uploadImage(file));
  return urls;
}

// ---------- dry run ----------
if (DRY_RUN) {
  for (const store of data.stores) {
    const logo = await resolveImages(`${store.key}-logo`);
    const cover = await resolveImages(`${store.key}-cover`);
    console.log(`\n${store.name} (${store.country}) — логотип: ${logo.length ? "есть" : "нет"}, обложка: ${cover.length ? "есть" : "нет"}`);
    for (const product of store.products) {
      const images = await resolveImages(`${store.key}-${product.key}`);
      console.log(`  ${images.length ? "✓" : "·"} ${product.name} — ${product.price} ₸, фото: ${images.length}`);
    }
  }
  printMissing();
  console.log("\nDry run: в Firebase ничего не записано.");
  process.exit(0);
}

// ---------- Firebase ----------
const { initializeApp } = await import("firebase/app");
const { getAuth, createUserWithEmailAndPassword, signInWithEmailAndPassword, signOut } = await import("firebase/auth");
const { getFirestore, doc, getDoc, setDoc, updateDoc, deleteField } = await import("firebase/firestore");

const googleServices = JSON.parse(await readFile(path.join(here, "..", "app", "google-services.json"), "utf8"));
const client = googleServices.client.find((c) => c.client_info?.android_client_info?.package_name === "kz.altyn.market")
  || googleServices.client[0];
const firebaseConfig = {
  apiKey: process.env.FIREBASE_API_KEY || client.api_key[0].current_key,
  projectId: googleServices.project_info.project_id,
  authDomain: `${googleServices.project_info.project_id}.firebaseapp.com`,
  storageBucket: googleServices.project_info.storage_bucket,
};

const app = initializeApp(firebaseConfig);
const auth = getAuth(app);
const db = getFirestore(app);

console.log(`Проект: ${firebaseConfig.projectId}`);

for (const [storeIndex, store] of data.stores.entries()) {
  const email = `altyn.demo.${store.key}@example.com`;
  const user = await signInOrCreate(email);
  const uid = user.uid;
  console.log(`\n${store.name}: продавец ${email} (${uid})`);

  // Профиль пользователя (как при регистрации в приложении)
  const userRef = doc(db, "users", uid);
  if (!(await getDoc(userRef)).exists()) {
    await setDoc(userRef, {
      uid,
      name: store.name,
      email,
      role: "BUYER",
      photoUrl: "",
      createdAt: Date.now(),
    });
  }

  // Магазин
  const logoUrl = (await resolveImages(`${store.key}-logo`))[0] || "";
  const coverUrl = (await resolveImages(`${store.key}-cover`))[0] || "";
  const storeRef = doc(db, "stores", uid);
  const storeSnap = await getDoc(storeRef);
  const storeFields = {
    name: store.name,
    description: store.description,
    accentColor: store.accentColor,
    country: store.country,
  };
  if (!storeSnap.exists()) {
    await setDoc(storeRef, {
      storeId: uid,
      ownerId: uid,
      ...storeFields,
      logoUrl,
      coverUrl,
      rating: 0,
      reviewCount: 0,
      isVerified: false,
    });
    console.log("  магазин создан");
  } else {
    await updateDoc(storeRef, {
      ...storeFields,
      logoUrl: logoUrl || storeSnap.get("logoUrl") || "",
      coverUrl: coverUrl || storeSnap.get("coverUrl") || "",
    });
    console.log("  магазин обновлён");
  }

  // Товары
  for (const [productIndex, product] of store.products.entries()) {
    const productId = `${store.key}-${product.key}`;
    const images = await resolveImages(productId);
    const productRef = doc(db, "products", productId);
    const productSnap = await getDocOrMissing(productRef);
    const fields = {
      name: product.name,
      description: product.description,
      price: product.price,
      stock: product.stock,
      categoryId: product.categoryId,
      isActive: true,
    };

    if (!productSnap.exists()) {
      await step(`создание товара ${productId}`, () => setDoc(productRef, {
        productId,
        sellerId: uid,
        storeId: uid,
        ...fields,
        ...(product.oldPrice ? { oldPrice: product.oldPrice } : {}),
        images,
        rating: 0,
        reviewCount: 0,
        orderCount: 0,
        // Разные даты, чтобы часть товаров считалась «новыми» (до 30 дней)
        createdAt: Date.now() - (storeIndex * 5 + productIndex) * 2 * DAY,
      }));
      console.log(`  + ${product.name}${images.length ? "" : " (без фото)"}`);
    } else {
      await step(`обновление товара ${productId}`, () => updateDoc(productRef, {
        ...fields,
        oldPrice: product.oldPrice ?? deleteField(),
        ...(images.length ? { images } : {}),
      }));
      console.log(`  ~ ${product.name}${images.length ? "" : " (фото не менялось)"}`);
    }
  }

  await signOut(auth);
}

printMissing();
console.log(`\nГотово. Пароль всех демо-продавцов: ${process.env.SEED_PASSWORD ? "из SEED_PASSWORD" : PASSWORD}`);
console.log("Галочку «проверенный бренд» (isVerified = true) поставьте вручную в консоли Firebase.");
process.exit(0);

// ---------- helpers ----------

// Правила не дают читать несуществующий товар (resource == null), поэтому
// «нет доступа» при проверке значит «товара ещё нет».
async function getDocOrMissing(ref) {
  try {
    return await getDoc(ref);
  } catch (error) {
    if (error.code === "permission-denied") return { exists: () => false };
    throw error;
  }
}

// Добавляет к ошибке название шага, чтобы было видно, что именно не прошло.
async function step(name, action) {
  try {
    return await action();
  } catch (error) {
    throw new Error(`${name}: ${error.code || ""} ${error.message}`);
  }
}
async function signInOrCreate(email) {
  try {
    return (await createUserWithEmailAndPassword(auth, email, PASSWORD)).user;
  } catch (error) {
    if (error.code === "auth/email-already-in-use") {
      return (await signInWithEmailAndPassword(auth, email, PASSWORD)).user;
    }
    if (error.code === "auth/operation-not-allowed") {
      throw new Error("Включите вход по Email/Password: Firebase Console → Authentication → Sign-in method.");
    }
    if (String(error.code).includes("api-key") || String(error.message).includes("API_KEY")) {
      throw new Error(
        "Ключ из google-services.json не подходит для Node. Создайте Web app в Firebase Console → Project settings " +
        "и запустите так: $env:FIREBASE_API_KEY=\"<apiKey web-приложения>\"; node seed-demo.mjs"
      );
    }
    throw error;
  }
}

function printMissing() {
  if (missing.length === 0) return;
  console.log(`\nНет фото для ${missing.length} позиций. Положите файлы в seed/images с такими именами (jpg, png или webp, до 5 МБ):`);
  for (const base of [...new Set(missing)]) console.log(`  ${base}.jpg`);
  console.log("Можно добавить ещё фото к товару: <имя>-2.jpg, <имя>-3.jpg. После этого запустите скрипт ещё раз.");
}

function validate({ stores }) {
  if (!Array.isArray(stores) || stores.length === 0) throw new Error("demo-data.json: нет магазинов");
  const keys = new Set();
  for (const store of stores) {
    if (!/^[a-z0-9-]+$/.test(store.key) || keys.has(store.key)) throw new Error(`Неверный или повторный key магазина: ${store.key}`);
    keys.add(store.key);
    if (!store.name?.trim()) throw new Error(`${store.key}: пустое name`);
    if (!/^#[0-9A-Fa-f]{6}$/.test(store.accentColor)) throw new Error(`${store.key}: accentColor должен быть #RRGGBB`);
    if (!/^[A-Z]{2}$/.test(store.country)) throw new Error(`${store.key}: country должен быть ISO-кодом, например KZ`);
    const productKeys = new Set();
    for (const p of store.products) {
      if (!/^[a-z0-9-]+$/.test(p.key) || productKeys.has(p.key)) throw new Error(`${store.key}: неверный или повторный key товара ${p.key}`);
      productKeys.add(p.key);
      if (!CATEGORIES.includes(p.categoryId)) throw new Error(`${store.key}-${p.key}: неизвестная категория ${p.categoryId}`);
      if (!Number.isInteger(p.price) || p.price <= 0) throw new Error(`${store.key}-${p.key}: price должен быть целым > 0`);
      if (!Number.isInteger(p.stock) || p.stock < 0) throw new Error(`${store.key}-${p.key}: stock должен быть целым ≥ 0`);
      if (p.oldPrice !== undefined && (!Number.isInteger(p.oldPrice) || p.oldPrice <= p.price)) {
        throw new Error(`${store.key}-${p.key}: oldPrice должен быть больше price`);
      }
    }
  }
}
