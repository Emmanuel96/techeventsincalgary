import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpResponse, provideHttpClient } from '@angular/common/http';
import { FormBuilder } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { Subject, from, of } from 'rxjs';

import { GroupService } from '../service/group.service';
import { IGroup } from '../group.model';
import { GroupFormService } from './group-form.service';

import { GroupUpdateComponent } from './group-update.component';

describe('Group Management Update Component', () => {
  let comp: GroupUpdateComponent;
  let fixture: ComponentFixture<GroupUpdateComponent>;
  let activatedRoute: ActivatedRoute;
  let groupFormService: GroupFormService;
  let groupService: GroupService;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [GroupUpdateComponent],
      providers: [
        provideHttpClient(),
        FormBuilder,
        {
          provide: ActivatedRoute,
          useValue: {
            params: from([{}]),
          },
        },
      ],
    })
      .overrideTemplate(GroupUpdateComponent, '')
      .compileComponents();

    fixture = TestBed.createComponent(GroupUpdateComponent);
    activatedRoute = TestBed.inject(ActivatedRoute);
    groupFormService = TestBed.inject(GroupFormService);
    groupService = TestBed.inject(GroupService);
    jest.spyOn(groupService, 'query').mockReturnValue(of(new HttpResponse({ body: [] })));

    comp = fixture.componentInstance;
  });

  describe('ngOnInit', () => {
    it('Should update editForm', () => {
      const group: IGroup = { id: 456 };

      activatedRoute.data = of({ group });
      comp.ngOnInit();

      expect(comp.group).toEqual(group);
    });
  });

  describe('save', () => {
    it('Should call update service on save for existing entity', () => {
      // GIVEN
      const saveSubject = new Subject<HttpResponse<IGroup>>();
      const group = { id: 123, name: 'Calgary Tech', organizerId: 'calgary', eventSource: 'MEET_UP' as const };
      jest.spyOn(groupFormService, 'getGroup').mockReturnValue(group);
      jest.spyOn(groupService, 'update').mockReturnValue(saveSubject);
      jest.spyOn(comp, 'previousState');
      activatedRoute.data = of({ group });
      comp.ngOnInit();

      comp.editForm.patchValue({ name: 'Calgary Tech', organizerId: 'calgary' });
      comp.isUrlValid = true;
      // WHEN
      comp.save();
      expect(comp.isSaving).toEqual(true);
      saveSubject.next(new HttpResponse({ body: group }));
      saveSubject.complete();

      // THEN
      expect(groupFormService.getGroup).toHaveBeenCalled();
      expect(comp.previousState).toHaveBeenCalled();
      expect(groupService.update).toHaveBeenCalledWith(expect.objectContaining(group));
      expect(comp.isSaving).toEqual(false);
    });

    it('Should call create service on save for new entity', () => {
      // GIVEN
      const saveSubject = new Subject<HttpResponse<IGroup>>();
      const group = { id: 123, name: 'Calgary Tech', organizerId: 'calgary', eventSource: 'MEET_UP' as const };
      jest.spyOn(groupFormService, 'getGroup').mockReturnValue({ id: null });
      jest.spyOn(groupService, 'create').mockReturnValue(saveSubject);
      jest.spyOn(comp, 'previousState');
      activatedRoute.data = of({ group: null });
      comp.ngOnInit();

      comp.editForm.patchValue({ name: 'Calgary Tech', organizerId: 'calgary' });
      comp.isUrlValid = true;
      // WHEN
      comp.save();
      expect(comp.isSaving).toEqual(true);
      saveSubject.next(new HttpResponse({ body: group }));
      saveSubject.complete();

      // THEN
      expect(groupFormService.getGroup).toHaveBeenCalled();
      expect(groupService.create).toHaveBeenCalled();
      expect(comp.isSaving).toEqual(false);
      expect(comp.previousState).toHaveBeenCalled();
    });

    it('Should set isSaving to false on error', () => {
      // GIVEN
      const saveSubject = new Subject<HttpResponse<IGroup>>();
      const group = { id: 123, name: 'Calgary Tech', organizerId: 'calgary', eventSource: 'MEET_UP' as const };
      jest.spyOn(groupService, 'update').mockReturnValue(saveSubject);
      jest.spyOn(comp, 'previousState');
      activatedRoute.data = of({ group });
      comp.ngOnInit();

      comp.editForm.patchValue({ name: 'Calgary Tech', organizerId: 'calgary' });
      comp.isUrlValid = true;
      // WHEN
      comp.save();
      expect(comp.isSaving).toEqual(true);
      saveSubject.error('This is an error!');

      // THEN
      expect(groupService.update).toHaveBeenCalled();
      expect(comp.isSaving).toEqual(false);
      expect(comp.previousState).not.toHaveBeenCalled();
    });
  });
  it('invalidates a checked URL when the URL changes and ignores stale responses', () => {
    activatedRoute.data = of({ group: null });
    comp.ngOnInit();
    const response = new Subject<IGroup>();
    jest.spyOn(groupService, 'checkUrl').mockReturnValue(response);
    comp.editForm.controls.eventSourceUrl.setValue('https://luma.com/first');
    comp.checkEventSourceUrl();
    comp.editForm.controls.eventSourceUrl.setValue('https://luma.com/second');
    response.next({ id: 0, name: 'First', organizerId: 'luma:first', eventSource: 'LUMA' });
    expect(comp.isUrlValid).toBe(false);
    expect(comp.editForm.controls.name.value).not.toBe('First');
    expect(comp.checkingUrl).toBe(false);
  });

  it('fills Luma details without turning a new community into an existing one', () => {
    activatedRoute.data = of({ group: null });
    comp.ngOnInit();
    jest
      .spyOn(groupService, 'checkUrl')
      .mockReturnValue(of({ id: 0, name: 'Calgary Tech', organizerId: 'luma:calgary', eventSource: 'LUMA' }));
    comp.editForm.controls.eventSourceUrl.setValue('https://luma.com/calgary');
    comp.checkEventSourceUrl();
    expect(comp.editForm.controls.id.value).toBeNull();
    expect(comp.editForm.controls.eventSource.value).toBe('LUMA');
    expect(comp.isUrlValid).toBe(true);
    comp.editForm.controls.eventSourceUrl.setValue('https://luma.com/other');
    expect(comp.isUrlValid).toBe(false);
  });

  it('does not save an unchecked community', () => {
    const create = jest.spyOn(groupService, 'create');
    comp.save();
    expect(create).not.toHaveBeenCalled();
  });
  it('keeps the existing community id when checking a replacement link', () => {
    activatedRoute.data = of({ group: { id: 42, name: 'Old', organizerId: 'old', eventSource: 'MEET_UP' } });
    comp.ngOnInit();
    jest.spyOn(groupService, 'checkUrl').mockReturnValue(of({ id: 0, name: 'New', organizerId: 'luma:new', eventSource: 'LUMA' }));
    comp.editForm.controls.eventSourceUrl.setValue('https://luma.com/new');
    comp.checkEventSourceUrl();
    expect(comp.editForm.controls.id.value).toBe(42);
    expect(comp.isUrlValid).toBe(true);
  });
  it('blocks adding a source that already belongs to another community', () => {
    activatedRoute.data = of({ group: null });
    comp.ngOnInit();
    jest
      .spyOn(groupService, 'checkUrl')
      .mockReturnValue(of({ id: 42, name: 'Existing', organizerId: 'luma:cal-123', eventSource: 'LUMA' }));
    comp.editForm.controls.eventSourceUrl.setValue('https://luma.com/existing');
    comp.checkEventSourceUrl();
    expect(comp.duplicateGroup?.id).toBe(42);
    expect(comp.isUrlValid).toBe(false);
    const create = jest.spyOn(groupService, 'create');
    comp.save();
    expect(create).not.toHaveBeenCalled();
  });

  it('requires explicit confirmation to migrate and sends the original community id', () => {
    activatedRoute.data = of({ group: { id: 42, name: 'Existing', organizerId: 'old', eventSource: 'MEET_UP' } });
    comp.ngOnInit();
    jest
      .spyOn(groupService, 'checkUrl')
      .mockReturnValue(of({ id: 0, name: 'Remote name', organizerId: 'luma:cal-new', eventSource: 'LUMA' }));
    comp.editForm.controls.eventSourceUrl.setValue('https://luma.com/new');
    comp.checkEventSourceUrl();
    const update = jest.spyOn(groupService, 'update').mockReturnValue(new Subject());
    expect(comp.sourceChanged).toBe(true);
    comp.save();
    expect(update).not.toHaveBeenCalled();
    comp.migrationConfirmed = true;
    comp.save();
    expect(update).toHaveBeenCalledWith(expect.objectContaining({ id: 42, name: 'Existing', migrationConfirmed: true }));
  });
});
