jest.mock('preact/compat', () => jest.requireActual<Record<string, unknown>>(`${process.cwd()}/node_modules/preact/compat/dist/compat.js`));
jest.mock('preact/hooks', () => jest.requireActual<Record<string, unknown>>(`${process.cwd()}/node_modules/preact/hooks/dist/hooks.js`));
// FullCalendar uses Preact; load its CommonJS build in Jest.
jest.mock('preact', () => jest.requireActual<Record<string, unknown>>(`${process.cwd()}/node_modules/preact/dist/preact.js`));

import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import dayjs from 'dayjs/esm';
import { EventService } from 'app/entities/event/service/event.service';
import HomeComponent from './home.component';

describe('Event dialog clicks', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [HomeComponent],
      providers: [provideRouter([]), { provide: EventService, useValue: { query: () => of({ body: [] }) } }],
    }).compileComponents();
  });

  it('allows RSVP navigation while only closing on backdrop clicks', () => {
    const fixture = TestBed.createComponent(HomeComponent);
    fixture.componentInstance.selectedEvent = {
      id: 1,
      eventTitle: 'Community meetup',
      event_date: dayjs('2026-12-01'),
      event_url: 'https://www.meetup.com/example/events/123/',
    };
    // Calendar date callbacks are unrelated to dialog navigation.
    fixture.componentInstance.calendarOptions.datesSet = undefined;
    fixture.detectChanges();
    const dialog: HTMLDialogElement = fixture.nativeElement.querySelector('dialog');
    const link: HTMLAnchorElement = dialog.querySelector('.event-link')!;
    const close = jest.spyOn(fixture.componentInstance, 'closeEvent').mockImplementation(() => {});
    const click = new MouseEvent('click', { bubbles: true, cancelable: true });
    link.dispatchEvent(click);
    expect(click.defaultPrevented).toBe(false);
    expect(link.href).toBe('https://www.meetup.com/example/events/123/');
    expect(link.target).toBe('_blank');
    expect(close).not.toHaveBeenCalled();
    dialog.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    expect(close).toHaveBeenCalledTimes(1);
  });
  it('does not classify Luma events with undisclosed locations as online or in person', () => {
    const fixture = TestBed.createComponent(HomeComponent);
    const event = {
      id: 1,
      eventTitle: 'Community meetup',
      eventSource: 'LUMA',
      event_date: dayjs('2026-12-01'),
      event_location: 'See event page for location',
    };
    const component = fixture.componentInstance;
    component.calendarOptions.datesSet = undefined;
    fixture.detectChanges();
    component.events = [event];
    expect(component.eventFormatLabel(event)).toBe('See event page');
    component.applyFilters();
    expect(component.filteredEvents).toEqual([event]);
    for (const format of ['online', 'inperson']) {
      component.format = format;
      component.applyFilters();
      expect(component.filteredEvents).toEqual([]);
    }
  });
});
