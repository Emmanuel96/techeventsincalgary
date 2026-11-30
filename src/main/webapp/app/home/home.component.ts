import { Component, ElementRef, OnDestroy, OnInit, ViewChild, inject } from '@angular/core';
import { RouterModule } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { Subject, takeUntil } from 'rxjs';
import { CalendarOptions } from '@fullcalendar/core';
import dayGridPlugin from '@fullcalendar/daygrid';
import { FullCalendarComponent, FullCalendarModule } from '@fullcalendar/angular';
import SharedModule from 'app/shared/shared.module';
import { EventService } from 'app/entities/event/service/event.service';
import { IEvent } from 'app/entities/event/event.model';

@Component({
  standalone: true,
  selector: 'jhi-home',
  templateUrl: './home.component.html',
  styleUrl: './home.component.scss',
  imports: [SharedModule, RouterModule, FormsModule, FullCalendarModule],
})
export default class HomeComponent implements OnInit, OnDestroy {
  @ViewChild('calendar') calendar?: FullCalendarComponent;
  @ViewChild('eventDialog') eventDialog?: ElementRef<HTMLDialogElement>;
  events: IEvent[] = [];
  filteredEvents: IEvent[] = [];
  communities: { id: string; name: string }[] = [];
  query = '';
  community = '';
  format = 'all';
  view: 'calendar' | 'list' = window.matchMedia('(max-width: 760px)').matches ? 'list' : 'calendar';
  monthLabel = '';
  monthStart = '';
  monthEnd = '';
  selectedEvent?: IEvent;
  loading = true;
  loadError = false;
  calendarOptions: CalendarOptions = {
    plugins: [dayGridPlugin],
    initialView: 'dayGridMonth',
    headerToolbar: false,
    height: 'auto',
    fixedWeekCount: false,
    dayMaxEvents: 3,
    displayEventTime: false,
    eventInteractive: true,
    eventOrder: 'start,sortTime',
    events: [],
    datesSet: info => {
      this.monthLabel = info.view.title;
      this.monthStart = this.localDateKey(info.view.currentStart);
      this.monthEnd = this.localDateKey(info.view.currentEnd);
    },
    eventClick: info => {
      const event = this.events.find(item => String(item.id) === info.event.id);
      if (event) this.openEvent(event);
    },
  };

  private readonly destroy$ = new Subject<void>();
  private readonly eventService = inject(EventService);

  ngOnInit(): void {
    this.loadEvents();
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  loadEvents(): void {
    this.loading = true;
    this.loadError = false;
    this.eventService
      .query()
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: response => {
          this.events = (response.body ?? []).filter(event => event.event_date?.isValid() && event.eventTitle);
          this.communities = Array.from(
            new Map(
              this.events
                .filter(event => event.organizerId)
                .map(event => [
                  this.communityKey(event),
                  {
                    id: this.communityKey(event),
                    name: this.groupName(event),
                  },
                ]),
            ).values(),
          ).sort((a, b) => a.name.localeCompare(b.name));
          this.applyFilters();
          this.loading = false;
        },
        error: () => {
          this.loading = false;
          this.loadError = true;
        },
      });
  }

  applyFilters(): void {
    const query = this.query.trim().toLowerCase();
    this.filteredEvents = this.events
      .filter(
        event =>
          (!query || `${event.eventTitle} ${this.groupName(event)} ${event.event_description ?? ''}`.toLowerCase().includes(query)) &&
          (!this.community || this.communityKey(event) === this.community) &&
          (this.format === 'all' || this.format === this.eventFormat(event)),
      )
      .sort((a, b) => a.event_date!.valueOf() - b.event_date!.valueOf());
    this.calendarOptions = {
      ...this.calendarOptions,
      events: this.filteredEvents.map(event => ({
        id: String(event.id),
        title: event.eventTitle ?? '',
        start: this.dateKey(event),
        allDay: true,
        classNames: [`event-${this.eventFormat(event)}`],
        extendedProps: { time: this.eventTime(event), group: this.groupName(event), sortTime: event.event_date!.valueOf() },
      })),
    };
  }

  get monthEvents(): IEvent[] {
    return this.filteredEvents.filter(event => this.dateKey(event) >= this.monthStart && this.dateKey(event) < this.monthEnd);
  }

  get upcomingCount(): number {
    return this.events.filter(event => event.event_date!.valueOf() >= Date.now()).length;
  }

  get hasFilters(): boolean {
    return !!(this.query || this.community || this.format !== 'all');
  }

  clearFilters(): void {
    this.query = '';
    this.community = '';
    this.format = 'all';
    this.applyFilters();
  }
  navigate(direction: 'prev' | 'next' | 'today'): void {
    this.calendar?.getApi()[direction]();
  }
  setView(view: 'calendar' | 'list'): void {
    this.view = view;
    if (view === 'calendar') requestAnimationFrame(() => this.calendar?.getApi().updateSize());
  }
  communityKey(event: IEvent): string {
    return event.communityId != null ? `community:${event.communityId}` : (event.organizerId ?? '');
  }
  groupName(event: IEvent): string {
    return event.eventGroupDisplayName ?? event.event_group_display_name ?? event.organizerId ?? 'Local community';
  }
  isOnline(event: IEvent): boolean {
    return !event.event_location?.trim() || /online|virtual|zoom/i.test(event.event_location);
  }
  eventFormat(event: IEvent): 'online' | 'inperson' | 'unknown' {
    if (event.eventSource === 'LUMA' && event.event_location === 'See event page for location') return 'unknown';
    return this.isOnline(event) ? 'online' : 'inperson';
  }
  eventFormatLabel(event: IEvent): string {
    return { online: 'Online', inperson: 'In person', unknown: 'See event page' }[this.eventFormat(event)];
  }
  eventTime(event: IEvent): string {
    return event.event_date!.toDate().toLocaleTimeString('en-CA', { timeZone: 'America/Edmonton', hour: 'numeric', minute: '2-digit' });
  }
  dateKey(event: IEvent): string {
    return event.event_date!.toDate().toLocaleDateString('en-CA', { timeZone: 'America/Edmonton' });
  }
  dateLabel(event: IEvent, options: Intl.DateTimeFormatOptions): string {
    return event.event_date!.toDate().toLocaleDateString('en-CA', { ...options, timeZone: 'America/Edmonton' });
  }
  openEvent(event: IEvent): void {
    this.selectedEvent = event;
    this.eventDialog?.nativeElement.showModal();
  }
  closeEvent(): void {
    this.eventDialog?.nativeElement.close();
  }
  onDialogClick(event: MouseEvent): void {
    if (event.target === this.eventDialog?.nativeElement) this.closeEvent();
  }
  safeEventUrl(event: IEvent): string | null {
    try {
      const url = new URL(event.event_url ?? '');
      return ['https:', 'http:'].includes(url.protocol) ? url.href : null;
    } catch {
      return null;
    }
  }
  private localDateKey(date: Date): string {
    return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
  }
}
