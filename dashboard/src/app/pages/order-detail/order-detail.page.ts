import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { Subscription, interval, startWith, switchMap } from 'rxjs';
import { ApiService } from '../../core/api.service';
import { Order, Saga } from '../../core/models';
import { isTerminalStatus } from '../../core/roles';

@Component({
  selector: 'app-order-detail-page',
  imports: [DatePipe, DecimalPipe, RouterLink, MatButtonModule],
  templateUrl: './order-detail.page.html',
  styleUrl: './order-detail.page.scss',
})
export class OrderDetailPage implements OnInit, OnDestroy {
  private readonly api = inject(ApiService);
  private readonly route = inject(ActivatedRoute);
  private poll?: Subscription;

  protected readonly order = signal<Order | null>(null);
  protected readonly saga = signal<Saga | null>(null);
  protected readonly error = signal('');

  ngOnInit(): void {
    const id = this.route.snapshot.paramMap.get('id');
    if (!id) {
      this.error.set('Missing order id');
      return;
    }
    this.poll = interval(1000)
      .pipe(
        startWith(0),
        switchMap(() => this.api.getOrder(id)),
      )
      .subscribe({
        next: (order) => {
          this.order.set(order);
          this.api.getSaga(id).subscribe({
            next: (saga) => this.saga.set(saga),
            error: () => undefined,
          });
          if (isTerminalStatus(order.status)) {
            this.poll?.unsubscribe();
          }
        },
        error: () => this.error.set('Could not load this order'),
      });
  }

  ngOnDestroy(): void {
    this.poll?.unsubscribe();
  }
}
