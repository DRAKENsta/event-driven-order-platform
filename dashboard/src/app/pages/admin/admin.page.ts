import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatTableModule } from '@angular/material/table';
import { ApiService } from '../../core/api.service';
import { DltRow, Order } from '../../core/models';

@Component({
  selector: 'app-admin-page',
  imports: [DatePipe, DecimalPipe, RouterLink, MatButtonModule, MatTableModule],
  templateUrl: './admin.page.html',
  styleUrl: './admin.page.scss',
})
export class AdminPage implements OnInit {
  private readonly api = inject(ApiService);

  protected readonly orders = signal<Order[]>([]);
  protected readonly failures = signal<Order[]>([]);
  protected readonly dlt = signal<DltRow[]>([]);
  protected readonly error = signal('');
  protected readonly orderColumns = ['createdAt', 'customerId', 'status', 'totalAmount', 'open'];
  protected readonly dltColumns = ['service', 'originalTopic', 'receivedAt', 'exceptionMessage', 'replay'];

  ngOnInit(): void {
    this.reload();
  }

  protected replay(row: DltRow): void {
    this.api.replayDlt(row.baseUrl, row.id).subscribe({
      next: () => this.reload(),
      error: (err: { error?: { detail?: string } }) =>
        this.error.set(err.error?.detail ?? 'Replay failed'),
    });
  }

  protected reload(): void {
    this.error.set('');
    this.api.listOrders().subscribe({
      next: (page) => this.orders.set(page.content),
      error: () => this.error.set('Could not load orders'),
    });
    this.api.listOrders('CANCELLED').subscribe({
      next: (page) => this.failures.set(page.content),
      error: () => undefined,
    });
    this.api.listAllDlt().subscribe({
      next: (rows) => this.dlt.set(rows),
      error: () => this.error.set('Could not load dead-letter messages'),
    });
  }
}
