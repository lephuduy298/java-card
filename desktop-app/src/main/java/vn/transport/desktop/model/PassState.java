package vn.transport.desktop.model;
import java.time.LocalDate;
public record PassState(int passScope,LocalDate passStart,LocalDate passEnd) { }
