// BarkBark Assistant on the PC: the same lists as the phone, through the same Firestore
// documents (users/{uid}/lists and users/{uid}/items, see app/.../sync/Merge.kt).
// Every change writes updatedAt and the phone's newest-wins merge takes it.
import { initializeApp } from "https://www.gstatic.com/firebasejs/11.0.2/firebase-app.js";
import { getAuth, GoogleAuthProvider, onAuthStateChanged, signInWithPopup, signOut }
  from "https://www.gstatic.com/firebasejs/11.0.2/firebase-auth.js";
import { getFirestore, collection, doc, onSnapshot, setDoc, writeBatch }
  from "https://www.gstatic.com/firebasejs/11.0.2/firebase-firestore.js";
import { firebaseConfig } from "./firebase-config.js";

const fb = initializeApp(firebaseConfig);
const auth = getAuth(fb);
const db = getFirestore(fb);

const $ = (id) => document.getElementById(id);
const app = $("app");
let lists = new Map(), items = new Map(), current = null, showDone = false, stops = [];
// The item being edited, and the text typed so far (kept when a sync redraws the page).
let editing = null, editText = "", redrawing = false;

function stamp(prev = 0) { return Math.max(Date.now(), prev + 1); }

function toast(text) {
  const m = $("msg");
  m.textContent = text;
  m.style.display = "block";
  clearTimeout(toast.t);
  toast.t = setTimeout(() => (m.style.display = "none"), 3000);
}

function setDot(state) {
  const d = $("dot");
  d.style.background = { synced: "var(--green)", offline: "var(--grey)", problem: "var(--amber)" }[state];
  d.title = { synced: "In sync", offline: "Offline", problem: "Something needs you" }[state];
}

function fail(e) {
  console.error(e);
  setDot("problem");
  toast(e.code === "permission-denied" ? "The cloud refused access." : "Couldn't save: " + (e.message || e));
}

const listsRef = (uid) => collection(db, "users", uid, "lists");
const itemsRef = (uid) => collection(db, "users", uid, "items");

onAuthStateChanged(auth, (user) => {
  stops.forEach((s) => s());
  stops = [];
  lists.clear(); items.clear();
  $("signout").hidden = !user;
  $("who").textContent = user ? user.email : "";
  if (!user) return showSignIn();
  app.innerHTML = '<div class="center" style="flex:1">Loading your lists…</div>';
  const loaded = new Set();
  const watch = (ref, map) => onSnapshot(ref, { includeMetadataChanges: true }, (snap) => {
    setDot(snap.metadata.fromCache ? "offline" : "synced");
    snap.docChanges().forEach((c) => {
      if (c.type === "removed") map.delete(c.doc.id); else map.set(c.doc.id, c.doc.data());
    });
    loaded.add(map);
    if (loaded.size === 2) { if (!snap.metadata.fromCache) seedIfEmpty(user.uid); render(); }
  }, fail);
  stops.push(watch(listsRef(user.uid), lists), watch(itemsRef(user.uid), items));
});

$("signout").onclick = () => signOut(auth);

function showSignIn() {
  setDot("offline");
  app.innerHTML = `<div class="center" style="flex:1">
    <p>Sign in with the Google account your phone syncs to.</p>
    <button class="primary" id="signin">Sign in with Google</button></div>`;
  $("signin").onclick = () =>
    signInWithPopup(auth, new GoogleAuthProvider()).catch((e) => {
      if (e.code !== "auth/popup-closed-by-user" && e.code !== "auth/cancelled-popup-request") toast("Sign-in failed: " + e.message);
    });
}

// The phone makes these two on first start with the same ids, so both sides end up with one pair.
let seeded = false;
function seedIfEmpty(uid) {
  if (seeded || lists.size) return;
  seeded = true;
  const b = writeBatch(db);
  b.set(doc(listsRef(uid), "default-shopping"), { name: "Shopping", kind: "shopping", createdAt: 0, updatedAt: 0, deleted: false });
  b.set(doc(listsRef(uid), "default-todo"), { name: "To-do", kind: "todo", createdAt: 1, updatedAt: 0, deleted: false });
  b.commit().catch(fail);
}

const visibleLists = () => [...lists].filter(([, l]) => !l.deleted)
  .sort(([, a], [, b]) => a.createdAt - b.createdAt || a.name.localeCompare(b.name));
const listItems = (id) => [...items].filter(([, i]) => i.listId === id && !i.deleted);

function render() {
  const ls = visibleLists();
  if (!ls.some(([id]) => id === current)) current = ls.length ? ls[0][0] : null;
  const typed = $("add") ? $("add").value : "";
  const hadFocus = document.activeElement && document.activeElement.id === "add";

  const nav = ls.map(([id, l]) => {
    const left = listItems(id).filter(([, i]) => !i.done).length;
    return `<a data-list="${id}" class="${id === current ? "on" : ""}">${esc(l.name)}<small>${left || ""}</small></a>`;
  }).join("");

  let body = '<div class="empty">No lists yet.</div>';
  if (current) {
    const its = listItems(current);
    const open = its.filter(([, i]) => !i.done).sort(([, a], [, b]) => b.createdAt - a.createdAt);
    const done = its.filter(([, i]) => i.done).sort(([, a], [, b]) => b.updatedAt - a.updatedAt);
    const kind = lists.get(current).kind;
    body = `<form id="addform"><input type="text" id="add" autocomplete="off"
              placeholder="${kind === "todo" ? "Add a task" : "Add an item"}"><button class="primary">Add</button></form>
      <ul>${open.map(row).join("") || '<div class="empty">Nothing here yet.</div>'}</ul>
      ${done.length ? `<div class="bar"><button class="fold" id="fold">${showDone ? "▾" : "▸"} Done (${done.length})</button>
        <button id="clear">Clear done</button></div>${showDone ? `<ul>${done.map(row).join("")}</ul>` : ""}` : ""}`;
  }
  // Replacing the page can fire blur on the edit box; that's a redraw, not the user leaving it.
  redrawing = true;
  app.innerHTML = `<nav>${nav}</nav><section>${body}</section>`;
  redrawing = false;

  app.querySelectorAll("nav a").forEach((a) => (a.onclick = () => { current = a.dataset.list; showDone = false; editing = null; render(); $("add").focus(); }));
  if (!current) return;
  const add = $("add");
  add.value = typed;
  const box = $("editbox");
  if (box) {
    box.focus();
    box.setSelectionRange(box.value.length, box.value.length);
    box.oninput = () => (editText = box.value);
    box.onkeydown = (e) => {
      if (e.key === "Enter") finishEdit(true);
      else if (e.key === "Escape") finishEdit(false);
    };
    box.onblur = () => finishEdit(true);
  } else if (hadFocus || !document.activeElement || document.activeElement === document.body) add.focus();
  $("addform").onsubmit = (e) => { e.preventDefault(); addItem(add.value); add.value = ""; };
  app.querySelectorAll("li").forEach((li) => {
    const id = li.dataset.id;
    li.querySelector("input[type=checkbox]").onchange = () => edit(id, { done: !items.get(id).done });
    if (id === editing) return;
    li.querySelector("span").onclick = () => edit(id, { done: !items.get(id).done });
    li.querySelector(".ed").onclick = () => startEdit(id);
    li.querySelector(".x").onclick = () => edit(id, { deleted: true }, `Deleted "${items.get(id).text}"`);
  });
  if ($("fold")) $("fold").onclick = () => { showDone = !showDone; render(); };
  if ($("clear")) $("clear").onclick = clearDone;
}

function row([id, i]) {
  const check = `<input type="checkbox" ${i.done ? "checked" : ""}>`;
  if (id === editing) {
    return `<li data-id="${id}">${check}<input type="text" class="edit" id="editbox" value="${esc(editText)}"></li>`;
  }
  return `<li data-id="${id}" class="${i.done ? "done" : ""}">${check}
    <span title="Click to tick">${esc(i.text)}</span><button class="ed" title="Edit">✎</button><button class="x" title="Delete">✕</button></li>`;
}

function startEdit(id) {
  editing = id;
  editText = items.get(id).text;
  render();
}

// Enter or clicking away saves; Esc cancels. An emptied item keeps its old text.
function finishEdit(save) {
  if (!editing || redrawing) return;
  const id = editing, text = editText.trim();
  editing = null;
  const i = items.get(id);
  if (save && i && text && text !== i.text) edit(id, { text });
  render();
}

function esc(s) {
  return String(s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]);
}

function addItem(text) {
  text = text.trim();
  if (!text || !current) return;
  const t = Date.now();
  setDoc(doc(itemsRef(auth.currentUser.uid), crypto.randomUUID()),
    { listId: current, text, done: false, createdAt: t, updatedAt: t, deleted: false }).catch(fail);
}

function edit(id, change, message) {
  const i = items.get(id);
  setDoc(doc(itemsRef(auth.currentUser.uid), id), { ...i, ...change, updatedAt: stamp(i.updatedAt) }).catch(fail);
  if (message) toast(message);
}

function clearDone() {
  const b = writeBatch(db);
  listItems(current).filter(([, i]) => i.done).forEach(([id, i]) =>
    b.set(doc(itemsRef(auth.currentUser.uid), id), { ...i, deleted: true, updatedAt: stamp(i.updatedAt) }));
  b.commit().catch(fail);
}
