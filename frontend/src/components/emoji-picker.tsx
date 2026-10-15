"use client";

import { useState } from "react";
import { cn } from "@/components/ui";

const CATEGORIES: Array<{ label: string; icon: string; emojis: string }> = [
  {
    label: "Smileys & people",
    icon: "😀",
    emojis:
      "😀 😃 😄 😁 😆 😅 🤣 😂 🙂 🙃 😉 😊 😇 🥰 😍 🤩 😘 😗 😚 😙 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🤫 🤔 🤐 🤨 😐 😑 😶 😏 😒 🙄 😬 😌 😔 😪 🤤 😴 😷 🤒 🤕 🤢 🤮 🥵 🥶 🥴 😵 🤯 🤠 🥳 😎 🤓 🧐 😕 😟 🙁 😮 😯 😲 😳 🥺 😦 😧 😨 😰 😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 🥱 😤 😡 😠 🤬 😈 👿 💀 💩 🤡 👻 👽 🤖",
  },
  {
    label: "Gestures",
    icon: "👍",
    emojis:
      "👍 👎 👌 🤌 🤏 ✌️ 🤞 🤟 🤘 🤙 👈 👉 👆 👇 ☝️ ✋ 🤚 🖐️ 🖖 👋 👏 🙌 👐 🤲 🤝 🙏 ✍️ 💪 🫶 👀 🧠 🫡",
  },
  {
    label: "Hearts",
    icon: "❤️",
    emojis: "❤️ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 ❣️ 💕 💞 💓 💗 💖 💘 💝 💯 💢 💥 💫 💦 💨 🔥 ✨ ⭐ 🌟",
  },
  {
    label: "Activities & food",
    icon: "🎉",
    emojis: "🎉 🎊 🎂 🎁 🎈 🏆 ⚽ 🏏 🏀 🎮 🎵 🎶 🎬 📸 ☕ 🍵 🍕 🍔 🍟 🌮 🍜 🍩 🍫 🍦 🍎 🍉 🍇 🥭 🍺 🥂",
  },
  {
    label: "Travel & objects",
    icon: "🚗",
    emojis: "🚗 🚕 🚌 🚲 ✈️ 🚀 🏠 🏢 🌍 🌙 ☀️ 🌧️ ⛈️ 🌈 📱 💻 ⌚ 📷 💡 📚 ✏️ 📌 📎 🔑 🔒 💰 💳 🛒 ⏰ 📅",
  },
  {
    label: "Symbols",
    icon: "✅",
    emojis: "✅ ❌ ❗ ❓ ⚠️ 🚫 ➕ ➖ ✔️ ☑️ 🔴 🟢 🔵 ⚪ ⚫ 🆗 🆕 🔝 🔜 ♻️ 💤 🔔 🔕 📍 🏁 🚩",
  },
];

export function EmojiPicker({ onPick }: { onPick: (emoji: string) => void }) {
  const [active, setActive] = useState(0);
  const category = CATEGORIES[active] ?? CATEGORIES[0]!;
  return (
    <div className="w-[min(360px,calc(100vw-2rem))] overflow-hidden rounded-2xl bg-panel shadow-xl ring-1 ring-line">
      <div className="flex border-b border-line px-2">
        {CATEGORIES.map((c, index) => (
          <button
            key={c.label}
            type="button"
            title={c.label}
            aria-label={c.label}
            onClick={() => setActive(index)}
            className={cn(
              "flex-1 border-b-2 py-2 text-lg transition-colors",
              index === active ? "border-primary" : "border-transparent opacity-60 hover:opacity-100",
            )}
          >
            {c.icon}
          </button>
        ))}
      </div>
      <p className="px-3 pt-2 text-xs font-medium text-muted">{category.label}</p>
      <div className="wa-scroll grid max-h-56 grid-cols-8 gap-0.5 overflow-y-auto p-2">
        {category.emojis.split(" ").map((emoji) => (
          <button
            key={emoji}
            type="button"
            onClick={() => onPick(emoji)}
            className="flex aspect-square items-center justify-center rounded-lg text-2xl hover:bg-hover"
          >
            {emoji}
          </button>
        ))}
      </div>
    </div>
  );
}
