"use client";

import { useParams } from "next/navigation";
import { DraftDirectView } from "@/components/draft-direct-view";

export default function DraftDirectPage() {
  const { userId } = useParams<{ userId: string }>();
  return <DraftDirectView key={userId} userId={userId} />;
}
