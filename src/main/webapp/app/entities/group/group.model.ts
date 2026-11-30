export interface IGroup {
  excluded?: boolean;
  migrationConfirmed?: boolean;
  id: number;
  name?: string | null;
  organizerId?: string | null;
  eventSource?: 'MEET_UP' | 'EVENTBRITE' | 'LUMA';
  eventSourceUrl?: string | null;
}

export type NewGroup = Omit<IGroup, 'id'> & { id: null };
