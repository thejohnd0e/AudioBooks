// /report: takes an error report sent from the app with «Отправить отчёт». The owner reads them at /s/<STATS_KEY>/reports.
import { takeReport } from '../lib/reports.js';

export const onRequestPost = takeReport;
