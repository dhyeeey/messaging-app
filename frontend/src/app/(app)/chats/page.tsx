import { MessageSquareText } from "lucide-react";

export default function ChatsIndex() {
  return (
    <div className="flex h-full flex-col items-center justify-center gap-4 bg-app px-6 text-center">
      <div className="flex size-24 items-center justify-center rounded-full bg-chip text-primary">
        <MessageSquareText className="size-12" />
      </div>
      <h2 className="text-2xl font-light text-fg">Messaging for web</h2>
      <p className="max-w-sm text-sm text-muted">
        Send and receive messages in real time. Pick a chat on the left, or start a new one with the pencil icon.
      </p>
    </div>
  );
}
