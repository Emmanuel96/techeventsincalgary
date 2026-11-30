import { Component, OnInit, OnDestroy, inject } from '@angular/core';
import { HttpResponse } from '@angular/common/http';
import { ActivatedRoute, RouterModule } from '@angular/router';
import { Observable, Subscription } from 'rxjs';
import { finalize } from 'rxjs/operators';

import SharedModule from 'app/shared/shared.module';
import { FormsModule, ReactiveFormsModule } from '@angular/forms';

import { IGroup } from '../group.model';
import { GroupService } from '../service/group.service';
import { GroupFormGroup, GroupFormService } from './group-form.service';

@Component({
  standalone: true,
  selector: 'jhi-group-update',
  templateUrl: './group-update.component.html',
  styleUrl: './group-update.component.scss',
  imports: [RouterModule, SharedModule, FormsModule, ReactiveFormsModule],
})
export class GroupUpdateComponent implements OnInit, OnDestroy {
  duplicateGroup: IGroup | null = null;
  possibleMatches: IGroup[] = [];
  migrationConfirmed = false;
  urlMessage = '';
  isSaving = false;
  group: IGroup | null = null;
  checkingUrl = false;
  isUrlValid = false;

  protected groupService = inject(GroupService);
  protected groupFormService = inject(GroupFormService);
  protected activatedRoute = inject(ActivatedRoute);

  // eslint-disable-next-line @typescript-eslint/member-ordering
  editForm: GroupFormGroup = this.groupFormService.createGroupFormGroup();

  private matchSubscription?: Subscription;
  private urlSubscription?: Subscription;
  private checkSubscription?: Subscription;

  ngOnInit(): void {
    this.urlSubscription = this.editForm.controls.eventSourceUrl.valueChanges.subscribe(() => {
      this.checkSubscription?.unsubscribe();
      this.isUrlValid = false;
      this.urlMessage = '';
      this.duplicateGroup = null;
      this.possibleMatches = [];
      this.migrationConfirmed = false;
      this.matchSubscription?.unsubscribe();
    });
    this.activatedRoute.data.subscribe(({ group }) => {
      this.group = group;
      if (group) {
        this.updateForm(group);
        this.editForm.controls.eventSourceUrl.setValue(this.communityUrl(group), { emitEvent: false });
        this.isUrlValid = true;
      }
    });
  }

  previousState(): void {
    window.history.back();
  }

  save(): void {
    if (this.editForm.invalid || !this.isUrlValid || this.checkingUrl || this.isSaving || (this.sourceChanged && !this.migrationConfirmed))
      return;
    this.isSaving = true;
    const group = { ...this.groupFormService.getGroup(this.editForm), migrationConfirmed: this.sourceChanged && this.migrationConfirmed };
    if (group.id !== null) {
      this.subscribeToSaveResponse(this.groupService.update(group));
    } else {
      this.subscribeToSaveResponse(this.groupService.create(group));
    }
  }

  ngOnDestroy(): void {
    this.matchSubscription?.unsubscribe();
    this.urlSubscription?.unsubscribe();
    this.checkSubscription?.unsubscribe();
  }

  get sourceChanged(): boolean {
    return (
      !!this.group &&
      (this.group.organizerId !== this.editForm.controls.organizerId.value ||
        this.group.eventSource !== this.editForm.controls.eventSource.value)
    );
  }

  get sourceName(): string {
    return { MEET_UP: 'Meetup', EVENTBRITE: 'Eventbrite', LUMA: 'Luma' }[this.editForm.controls.eventSource.value ?? 'MEET_UP'];
  }

  checkEventSourceUrl(): void {
    const url = this.editForm.controls.eventSourceUrl.value?.trim();
    if (!url) {
      this.urlMessage = 'Paste a community link first.';
      return;
    }
    this.checkSubscription?.unsubscribe();
    const id = this.editForm.controls.id.value;
    this.isUrlValid = false;
    this.checkingUrl = true;
    this.urlMessage = '';
    this.checkSubscription = this.groupService
      .checkUrl(url)
      .pipe(finalize(() => (this.checkingUrl = false)))
      .subscribe({
        next: (group: IGroup) => {
          if (group.id && group.id !== id) {
            this.duplicateGroup = group;
            this.urlMessage = 'This calendar already belongs to an existing community. Open it instead of adding a duplicate.';
            return;
          }
          this.editForm.patchValue({ ...group, id, name: this.group?.name ?? group.name, eventSourceUrl: url }, { emitEvent: false });
          if (!this.group && group.name) {
            this.matchSubscription = this.groupService.query({ search: group.name, size: 5, sort: ['name,asc'] }).subscribe({
              next: response => {
                this.possibleMatches = (response.body ?? []).filter(match => match.eventSource !== group.eventSource);
              },
              error: () => {
                this.possibleMatches = [];
              },
            });
          }
          this.isUrlValid = true;
          this.urlMessage = 'Community found. Review the name below, then save.';
        },
        error: () => {
          this.isUrlValid = false;
          this.urlMessage =
            'We couldn’t verify that link. Use a public Meetup group, Eventbrite organizer, or Luma calendar page and try again.';
        },
      });
  }

  protected subscribeToSaveResponse(result: Observable<HttpResponse<IGroup>>): void {
    result.pipe(finalize(() => this.onSaveFinalize())).subscribe({
      next: () => this.onSaveSuccess(),
      error: () => this.onSaveError(),
    });
  }

  protected onSaveSuccess(): void {
    this.previousState();
  }

  protected onSaveError(): void {
    this.urlMessage =
      'Could not save. The community may already exist or its source may have changed. Check the link again before retrying.';
    this.isUrlValid = false;
  }

  protected onSaveFinalize(): void {
    this.isSaving = false;
  }

  protected updateForm(group: IGroup): void {
    this.group = group;
    this.groupFormService.resetForm(this.editForm, group);
  }
  private communityUrl(group: IGroup): string {
    if (group.eventSourceUrl) return group.eventSourceUrl;
    if (group.eventSource === 'LUMA') return `https://luma.com/${group.organizerId?.replace(/^luma:/, '')}`;
    if (group.eventSource === 'EVENTBRITE') return `https://www.eventbrite.com/o/${group.organizerId}`;
    return `https://www.meetup.com/${group.organizerId}/`;
  }
}
